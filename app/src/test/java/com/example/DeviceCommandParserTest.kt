package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCommandParserTest {
  @Test
  fun `parses app launch in English and Hinglish`() {
    assertEquals(DeviceAction.OpenApp("WhatsApp"), DeviceCommandParser.parse("Open WhatsApp"))
    assertEquals(DeviceAction.OpenApp("YouTube"), DeviceCommandParser.parse("YouTube kholo"))
  }

  @Test
  fun `parses background mode and stop hands-free commands`() {
    assertEquals(DeviceAction.GoToBackground, DeviceCommandParser.parse("Background mein jao"))
    assertEquals(DeviceAction.GoToBackground, DeviceCommandParser.parse("Background pe jao"))
    assertEquals(DeviceAction.GoToBackground, DeviceCommandParser.parse("Please go to background"))
    assertEquals(DeviceAction.GoToBackground, DeviceCommandParser.parse("بیک گراؤنڈ میں جاؤ"))
    assertEquals(DeviceAction.GoToBackground, DeviceCommandParser.parse("بیک گراؤنڈ پہ جاؤ"))
    assertEquals(DeviceAction.StopHandsFree, DeviceCommandParser.parse("Chup ho jao"))
    assertEquals(DeviceAction.StopHandsFree, DeviceCommandParser.parse("stop listening"))
  }

  @Test
  fun `parses compound background plus WhatsApp commands`() {
    val actions = DeviceCommandParser.parseAll("Background pe jao aur WhatsApp kholo")
    assertEquals(listOf(DeviceAction.GoToBackground, DeviceAction.OpenApp("WhatsApp")), actions)

    val urActions = DeviceCommandParser.parseAll("بیک گراؤنڈ پہ جاؤ اور واٹس ایپ کھولو")
    assertEquals(listOf(DeviceAction.GoToBackground, DeviceAction.OpenApp("واٹس ایپ")), urActions)

    val goAndSearch = DeviceCommandParser.parseAll("Go to background and open YouTube")
    assertEquals(listOf(DeviceAction.GoToBackground, DeviceAction.OpenApp("YouTube")), goAndSearch)
  }

  @Test
  fun `parses Urdu and Hinglish WhatsApp and Google search commands`() {
    assertEquals(
      DeviceAction.SendWhatsAppDraft("Ali", "Assalam o Alaikum"),
      DeviceCommandParser.parse("WhatsApp open karke Ali ko message karo Assalam o Alaikum"),
    )
    assertEquals(
      DeviceAction.WebSearch("Pakistan cricket schedule", onYouTube = false),
      DeviceCommandParser.parse("Google open karke Pakistan cricket schedule search karo"),
    )
  }

  @Test
  fun `parses alarm timer battery and flashlight`() {
    val alarm = DeviceCommandParser.parse("Set alarm for 7:30 am")
    assertEquals(DeviceAction.SetAlarm(7, 30, "AM AI Alarm"), alarm)

    val timer = DeviceCommandParser.parse("Set timer for 5 minutes")
    assertEquals(DeviceAction.SetTimer(300, "AM AI Timer"), timer)

    assertEquals(DeviceAction.CheckBattery, DeviceCommandParser.parse("Check battery"))
    assertEquals(DeviceAction.CheckBattery, DeviceCommandParser.parse("Battery kitni hai"))

    assertEquals(DeviceAction.ToggleFlashlight(true), DeviceCommandParser.parse("Turn flashlight on"))
    assertEquals(DeviceAction.ToggleFlashlight(false), DeviceCommandParser.parse("Torch band karo"))
  }

  @Test
  fun `parses memory fact and communication intents`() {
    val fact = DeviceCommandParser.parse("AM, remember my car plate is ABC-123")
    assertTrue(fact is DeviceAction.RememberFact)
    assertEquals("my car plate is ABC-123", (fact as DeviceAction.RememberFact).factText)

    assertEquals(DeviceAction.CallContact("Ali"), DeviceCommandParser.parse("Call Ali"))
    assertEquals(
      DeviceAction.SendWhatsAppDraft("Mom", "Reached home"),
      DeviceCommandParser.parse("Send WhatsApp to Mom saying Reached home"),
    )
    assertEquals(
      DeviceAction.SendSmsDraft("Ahmed", "Running late"),
      DeviceCommandParser.parse("Send SMS to Ahmed saying Running late"),
    )
  }

  @Test
  fun `parses accessibility notification sms and system setting controls`() {
    assertEquals(DeviceAction.ReadScreen, DeviceCommandParser.parse("Read my screen"))
    assertEquals(DeviceAction.TapOnScreen("Send"), DeviceCommandParser.parse("Tap Send"))
    assertEquals(
      DeviceAction.TypeOnScreen("Hello there", autoSend = true),
      DeviceCommandParser.parse("Type Hello there and send"),
    )
    assertEquals(DeviceAction.ScrollScreen(forward = true), DeviceCommandParser.parse("Scroll down"))
    assertEquals(DeviceAction.ReadNotifications, DeviceCommandParser.parse("Read my notifications"))
    assertEquals(DeviceAction.ReadSmsInbox, DeviceCommandParser.parse("Read my SMS"))
    assertEquals(DeviceAction.SetBrightness(80), DeviceCommandParser.parse("Set brightness to 80%"))
    assertEquals(DeviceAction.ToggleDnd(true), DeviceCommandParser.parse("Turn on Do Not Disturb"))
  }

  @Test
  fun `parses camera calculator dialer settings date time and notes`() {
    assertEquals(DeviceAction.OpenCamera, DeviceCommandParser.parse("Open camera"))
    assertEquals(DeviceAction.OpenCalculator, DeviceCommandParser.parse("Open calculator"))
    assertEquals(DeviceAction.OpenDialer, DeviceCommandParser.parse("Open dialer"))
    assertEquals(DeviceAction.OpenLocationSettings, DeviceCommandParser.parse("Open location settings"))
    assertEquals(DeviceAction.OpenBatterySettings, DeviceCommandParser.parse("Open battery settings"))
    assertEquals(DeviceAction.OpenAppSettings("WhatsApp"), DeviceCommandParser.parse("Open WhatsApp app settings"))
    assertEquals(DeviceAction.TellDateTime, DeviceCommandParser.parse("What is the time"))
    assertEquals(DeviceAction.CreateNote("buy milk", "buy milk"), DeviceCommandParser.parse("Create a note buy milk"))
  }

  @Test
  fun `enforces safety confirmation for sensitive calls messages payments and deletions`() {
    assertNotNull(DeviceCommandParser.requiresSafetyConfirmation(DeviceAction.CallContact("Ali")))
    assertNotNull(DeviceCommandParser.requiresSafetyConfirmation(DeviceAction.SendSmsDraft("Ali", "Hi")))
    assertNotNull(DeviceCommandParser.requiresSafetyConfirmation(DeviceAction.SendWhatsAppDraft("Ali", "Hi")))
    assertNull(DeviceCommandParser.requiresSafetyConfirmation(DeviceAction.OpenCamera))

    assertNotNull(DeviceCommandParser.detectSensitiveActionIntent("Pay 5000 rupees now"))
    assertNotNull(DeviceCommandParser.detectSensitiveActionIntent("Delete my account"))
    assertNull(DeviceCommandParser.detectSensitiveActionIntent("Open YouTube and search music"))

    assertTrue(DeviceCommandParser.isConfirmationAffirmative("Yes confirm"))
    assertTrue(DeviceCommandParser.isConfirmationAffirmative("haan kar do"))
    assertFalse(DeviceCommandParser.isConfirmationAffirmative("Wait maybe"))
    assertTrue(DeviceCommandParser.isConfirmationNegative("Cancel"))
    assertTrue(DeviceCommandParser.isConfirmationNegative("nahi ruko"))
    assertFalse(DeviceCommandParser.isConfirmationNegative("Yes"))
  }

  @Test
  fun `parses Urdu, Roman Urdu, and English screen reading requests`() {
    assertEquals(
      DeviceAction.ReadScreen,
      DeviceCommandParser.parse("اسکرین میں اس چیز کو دیکھو یہاں کیا لکھی ہوئی ہے"),
    )
    assertEquals(DeviceAction.ReadScreen, DeviceCommandParser.parse("Screen pe kya likha hai"))
    assertEquals(DeviceAction.ReadScreen, DeviceCommandParser.parse("Look at my screen"))
    assertEquals(DeviceAction.ReadScreen, DeviceCommandParser.parse("Yahan kya likha hai"))
    assertTrue(DeviceCommandParser.mentionsScreenContext("اسکرین میں اس چیز کو دیکھو یہاں کیا لکھی ہوئی ہے"))
    assertTrue(DeviceCommandParser.mentionsScreenContext("Translate what does it say on this page"))
  }

  @Test
  fun `does not swallow multi-step in-app commands as plain OpenApp`() {
    assertNull(DeviceCommandParser.parse("Open YouTube and search nasheed"))
    assertNull(DeviceCommandParser.parse("YouTube khol kar naat chala do"))
    assertNull(DeviceCommandParser.parse("واٹس ایپ کھول کر اسٹیٹس چیک کرو"))
  }

  @Test
  fun `returns null for open conversational chat`() {
    assertNull(DeviceCommandParser.parse("Explain quantum computing in simple words"))
  }
}
