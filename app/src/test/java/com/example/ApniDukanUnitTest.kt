package com.example

import com.example.core.locale.LanguageRegistry
import com.example.core.locale.VoiceGender
import com.example.data.local.OrderStatus
import com.example.data.local.UserEntity
import com.example.data.local.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        assertTrue(OrderStatus.PENDING_CUSTOMER_CONFIRMATION in OrderStatus.customerCancellable)
        assertTrue(OrderStatus.NEW in OrderStatus.customerCancellable)
        assertFalse(OrderStatus.COMPLETED in OrderStatus.customerCancellable)
        assertFalse(OrderStatus.OUT_FOR_DELIVERY in OrderStatus.customerCancellable)
    }

    @Test
    fun userRoleSeparatesShopOwnerAndCustomer() {
        assertNotEquals(UserRole.SHOP_OWNER, UserRole.CUSTOMER)
        val defaultUser = UserEntity(identifier = "9999999999", ownerName = "Ramesh", passwordHash = "h")
        assertEquals(UserRole.SHOP_OWNER, defaultUser.role)
        val customerUser = UserEntity(
            identifier = "8888888888",
            ownerName = "Sita",
            passwordHash = "h",
            role = UserRole.CUSTOMER,
            phone = "8888888888",
            linkedShopId = 1L
        )
        assertEquals(UserRole.CUSTOMER, customerUser.role)
        assertEquals(1L, customerUser.linkedShopId)
    }
}
