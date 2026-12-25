package com.zovial.goscrap.ui.navigation

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val ADMIN_AUTH = "admin_auth"
    const val REGISTER = "register"
    const val REGISTER_CUSTOMER = "register_customer"
    const val REGISTER_AGENT = "register_agent"

    // Customer routes
    const val HOME = "home"
    const val MATERIALS = "materials"
    const val PICKUP = "pickup"

    // Pickup Agent routes
    const val AGENT_JOBS = "agent_jobs"

    // Admin routes
    const val ADMIN_DASHBOARD = "admin_dashboard"
    const val ADMIN_PICKUPS = "admin_pickups"
    const val ADMIN_MANAGE = "admin_manage"

    // Shared routes
    const val CHAT = "chat"
    const val NEW_CHAT = "new_chat"
    const val PROFILE = "profile"
    const val NOTIFICATIONS = "notifications"
    const val SETTINGS = "settings"
    const val SUPPORT = "support"
    const val ADDRESSES = "addresses"
    const val CHAT_DETAIL = "chat/{conversationId}"

    fun chatDetail(conversationId: String) = "chat/$conversationId"
}
