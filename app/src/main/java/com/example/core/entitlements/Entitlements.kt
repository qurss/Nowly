package com.example.core.entitlements

/**
 * Extensible entitlement boundary so optional Premium capabilities can be introduced
 * in future releases without refactoring screens, repositories, or navigation.
 *
 * In v1, every feature is completely free with no subscriptions, ads, or paywalls.
 */
enum class FeatureCapability {
    SPONTANEOUS_CHECKINS,
    CUSTOM_SCHEDULES,
    PHOTO_CHECKINS,
    VOICE_MESSAGES,
    GROUP_CHATS,
    GRANULAR_PRIVACY,
    CUSTOM_NOTIFICATION_SOUNDS,
}

interface EntitlementsProvider {
    val planTier: String
    fun isEnabled(capability: FeatureCapability): Boolean
}

class FreeTierEntitlementsProvider : EntitlementsProvider {
    override val planTier: String = "free"
    override fun isEnabled(capability: FeatureCapability): Boolean = true
}
