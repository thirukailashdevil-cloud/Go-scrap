package com.zovial.goscrap.ui.navigation

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val REGISTER = "register"

    const val HOME = "home"
    const val PICKUP = "pickup"
    const val CHAT = "chat"
    const val ACTIVITY = "activity"
    const val PROFILE = "profile"

    const val MATERIALS = "materials"
    const val NOTIFICATIONS = "notifications"
    const val SETTINGS = "settings"
    const val SUPPORT = "support"
    const val CHAT_DETAIL = "chat/{conversationId}"

    fun chatDetail(conversationId: String) = "chat/$conversationId"
}
