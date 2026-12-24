package com.example

import com.example.core.locale.LanguageRegistry
import com.example.core.locale.VoiceGender
import com.example.data.local.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApniDukanUnitTest {

    @Test
    fun registryContainsAll14IndianLanguagesWithVerifiedSarvamSupport() {
        val codes = LanguageRegistry.supportedLanguages.map { it.code }.toSet()
        assertEquals(14, LanguageRegistry.supportedLanguages.size)
        assertTrue(codes.containsAll(listOf("hi-Latn", "hi", "en", "bn", "mr", "gu", "ta", "te", "kn", "ml", "pa", "or", "as", "ur")))

        assertTrue(LanguageRegistry.findByCode("hi").sarvamTtsSupported)
        assertEquals("od-IN", LanguageRegistry.findByCode("or").sarvamTtsCode)
        assertFalse(LanguageRegistry.findByCode("as").sarvamTtsSupported)
        assertFalse(LanguageRegistry.findByCode("ur").sarvamTtsSupported)
        assertTrue(LanguageRegistry.findByCode("ur").isRtl)
        assertFalse(LanguageRegistry.findByCode("hi").isRtl)
    }

    @Test
    fun voiceResolutionHonorsGenderAndFallsBackGracefully() {
        val maleVoice = LanguageRegistry.resolveVoice("hi", VoiceGender.MALE)
        assertEquals(VoiceGender.MALE, maleVoice.gender)

        val femaleVoice = LanguageRegistry.resolveVoice("hi", VoiceGender.FEMALE)
        assertEquals(VoiceGender.FEMALE, femaleVoice.gender)

        val urduFallback = LanguageRegistry.resolveVoice("ur", VoiceGender.FEMALE)
        assertEquals("android_tts", urduFallback.provider)
        assertFalse(urduFallback.isVerified)
    }

    @Test
    fun orderStatusWorkflowRespectsDeliveryVsPickup() {
        assertEquals(OrderStatus.ACCEPTED, OrderStatus.nextStatus(OrderStatus.NEW, isDelivery = true))
        assertEquals(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.nextStatus(OrderStatus.PREPARING, isDelivery = true))
        assertEquals(OrderStatus.READY_FOR_PICKUP, OrderStatus.nextStatus(OrderStatus.PREPARING, isDelivery = false))
        assertEquals(OrderStatus.COMPLETED, OrderStatus.nextStatus(OrderStatus.READY_FOR_PICKUP, isDelivery = false))
        assertEquals(null, OrderStatus.nextStatus(OrderStatus.CANCELLED, isDelivery = false))
    }
}
