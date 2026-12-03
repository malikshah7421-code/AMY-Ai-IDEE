#!/usr/bin/env python3
"""Generate a gzip-compressed binary delta patch (AMYPATCH01) between two APKs.

Format:
  10 bytes: b"AMYPATCH01"
  GZIP stream (big-endian):
    32 bytes: base APK SHA-256
    32 bytes: target APK SHA-256
    8 bytes (uint64): target APK size
    Sequence of opcodes:
      0x01 (COPY): uint64 old_offset, uint32 length
      0x02 (INSERT): uint32 length, <length> raw bytes
      0x00 (END)
"""

from __future__ import annotations

import gzip
import hashlib
import struct
import sys
from pathlib import Path

MAGIC = b"AMYPATCH01"
OP_END = 0
OP_COPY = 1
OP_INSERT = 2

ANCHOR_SIZE = 64
INDEX_STRIDE = 128
MAX_BUCKET = 3
MAX_INSERT_CHUNK = 1024 * 1024


def build_index(old_data: bytes) -> dict[bytes, list[int]]:
  index: dict[bytes, list[int]] = {}
  limit = len(old_data) - ANCHOR_SIZE
  if limit < 0:
    return index
  zero_block = b"\x00" * ANCHOR_SIZE
  ff_block = b"\xff" * ANCHOR_SIZE
  for offset in range(0, limit + 1, INDEX_STRIDE):
    block = old_data[offset : offset + ANCHOR_SIZE]
    if block == zero_block or block == ff_block:
      continue
    bucket = index.get(block)
    if bucket is None:
      index[block] = [offset]
    elif len(bucket) < MAX_BUCKET:
      bucket.append(offset)
  return index


def extend_forward(old_data: bytes, new_data: bytes, old_pos: int, new_pos: int) -> int:
  old_len = len(old_data)
  new_len = len(new_data)
  matched = ANCHOR_SIZE
  for step in (65536, 4096, 256):
    while (
        old_pos + matched + step <= old_len
        and new_pos + matched + step <= new_len
        and old_data[old_pos + matched : old_pos + matched + step]
        == new_data[new_pos + matched : new_pos + matched + step]
    ):
      matched += step
  while (
      old_pos + matched < old_len
      and new_pos + matched < new_len
      and old_data[old_pos + matched] == new_data[new_pos + matched]
  ):
    matched += 1
  return matched


def emit_insert(out: gzip.GzipFile, data: memoryview, start: int, end: int) -> None:
  cursor = start
  while cursor < end:
    chunk_end = min(cursor + MAX_INSERT_CHUNK, end)
    chunk_len = chunk_end - cursor
    out.write(struct.pack(">BI", OP_INSERT, chunk_len))
    out.write(data[cursor:chunk_end])
    cursor = chunk_end


def generate_patch(old_path: Path, new_path: Path, patch_path: Path) -> tuple[str, str, int]:
  old_data = old_path.read_bytes()
  new_data = new_path.read_bytes()
  old_sha = hashlib.sha256(old_data).digest()
  new_sha = hashlib.sha256(new_data).digest()

  index = build_index(old_data)
  old_len = len(old_data)
  new_len = len(new_data)
  new_view = memoryview(new_data)

  patch_path.parent.mkdir(parents=True, exist_ok=True)
  with open(patch_path, "wb") as raw_out:
    raw_out.write(MAGIC)
    with gzip.GzipFile(fileobj=raw_out, mode="wb", compresslevel=6, mtime=0) as gz:
      gz.write(old_sha)
      gz.write(new_sha)
      gz.write(struct.pack(">Q", new_len))

      pos = 0
      pending_start = 0
      while pos + ANCHOR_SIZE <= new_len:
        candidates = index.get(new_data[pos : pos + ANCHOR_SIZE])
        if not candidates:
          pos += 1
          continue

        best_old = -1
        best_fwd = 0
        for cand_off in candidates:
          fwd = extend_forward(old_data, new_data, cand_off, pos)
          if fwd > best_fwd:
            best_fwd = fwd
            best_old = cand_off

        if best_old < 0 or best_fwd < ANCHOR_SIZE:
          pos += 1
          continue

        back = 0
        while (
            pos - back > pending_start
            and best_old - back > 0
            and new_data[pos - back - 1] == old_data[best_old - back - 1]
        ):
          back += 1

        match_new_start = pos - back
        match_old_start = best_old - back
        match_len = back + best_fwd

        if match_new_start > pending_start:
          emit_insert(gz, new_view, pending_start, match_new_start)

        gz.write(struct.pack(">BQI", OP_COPY, match_old_start, match_len))
        pos = match_new_start + match_len
        pending_start = pos

      if pending_start < new_len:
        emit_insert(gz, new_view, pending_start, new_len)

      gz.write(struct.pack(">B", OP_END))

  return old_sha.hex(), new_sha.hex(), patch_path.stat().st_size


def main() -> int:
  if len(sys.argv) != 4:
    print("Usage: generate_apk_patch.py <old.apk> <new.apk> <out.amypatch>", file=sys.stderr)
    return 2
  old_path = Path(sys.argv[1])
  new_path = Path(sys.argv[2])
  patch_path = Path(sys.argv[3])
  old_hex, new_hex, patch_size = generate_patch(old_path, new_path, patch_path)
  print(f"BASE_SHA256={old_hex}")
  print(f"TARGET_SHA256={new_hex}")
  print(f"PATCH_SIZE={patch_size}")
  return 0


if __name__ == "__main__":
  raise SystemExit(main())
