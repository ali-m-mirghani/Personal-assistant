package com.personal.assistant.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumbersTest {
    private fun intl(raw: String, cc: String = "20") = PhoneNumbers.toInternational(raw, cc)

    @Test fun localEgyptianNumber() = assertEquals("201012345678", intl("01012345678"))
    @Test fun withSpacesAndDashes() = assertEquals("201012345678", intl("010 1234-5678"))
    @Test fun plusPrefixKept() = assertEquals("201012345678", intl("+20 101 234 5678"))
    @Test fun doubleZeroPrefix() = assertEquals("966512345678", intl("00966512345678"))
    @Test fun otherCountryPlusIgnoresSetting() = assertEquals("14155550123", intl("+1 (415) 555-0123"))
    @Test fun easternDigits() = assertEquals("201012345678", intl("٠١٠١٢٣٤٥٦٧٨"))
    @Test fun easternDigitsWithPlus() = assertEquals("201012345678", intl("+٢٠١٠١٢٣٤٥٦٧٨"))
    @Test fun alreadyHasCountryCodeNoPlus() = assertEquals("201012345678", intl("201012345678"))
    @Test fun nationalWithoutZeroGetsCode() = assertEquals("201012345678", intl("1012345678"))
    @Test fun leadingZeroWithoutCountryCodeIsRejected() = assertNull(intl("01012345678", ""))
    @Test fun noCountryCodeAndNoPrefixKeepsDigits() = assertEquals("14155550123", intl("14155550123", ""))
    @Test fun countryCodeSettingVariants() {
        assertEquals("20", PhoneNumbers.cleanCountryCode("+20"))
        assertEquals("20", PhoneNumbers.cleanCountryCode("0020"))
        assertEquals("20", PhoneNumbers.cleanCountryCode(" ٢٠ "))
        assertEquals("", PhoneNumbers.cleanCountryCode(""))
    }
    @Test fun tooShortRejected() = assertNull(intl("12345"))
    @Test fun tooLongRejected() = assertNull(intl("+1234567890123456"))
    @Test fun lettersOnlyRejected() = assertNull(intl("abc"))
    @Test fun emptyRejected() = assertNull(intl(""))
    @Test fun displayAddsPlus() = assertEquals("+201012345678", PhoneNumbers.display("201012345678"))
    @Test fun plausibleAcceptsEasternDigits() = assertTrue(PhoneNumbers.isPlausible("+٢٠١٠١٢٣٤٥٦٧٨"))
    @Test fun plausibleRejectsShort() = assertFalse(PhoneNumbers.isPlausible("12345"))
    @Test fun plausibleRejectsLetters() = assertFalse(PhoneNumbers.isPlausible("0101234abcd"))
}
