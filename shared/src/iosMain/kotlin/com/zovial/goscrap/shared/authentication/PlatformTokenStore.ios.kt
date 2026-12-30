package com.zovial.goscrap.shared.authentication

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Apple Keychain implementation of SecureTokenStore.
 * Stores tokens and session metadata encrypted by iOS Keychain rather than UserDefaults.
 */
@OptIn(ExperimentalForeignApi::class)
class AppleKeychainTokenStore(
    private val service: String = "com.zovial.goscrap.session",
) : SecureTokenStore {

    override fun getAccessToken(): String = read(KEY_ACCESS).orEmpty()
    override fun getRefreshToken(): String = read(KEY_REFRESH).orEmpty()

    override fun saveTokens(accessToken: String, refreshToken: String) {
        write(KEY_ACCESS, accessToken)
        write(KEY_REFRESH, refreshToken)
    }

    override fun saveUserJson(json: String) {
        write(KEY_USER, json)
    }

    override fun getUserJson(): String = read(KEY_USER).orEmpty()

    override fun getOrCreateDeviceId(): String {
        val existing = read(KEY_DEVICE_ID)
        if (!existing.isNullOrBlank()) return existing
        val created = "ios-${NSUUID().UUIDString.lowercase()}"
        write(KEY_DEVICE_ID, created)
        return created
    }

    override fun clear() {
        delete(KEY_ACCESS)
        delete(KEY_REFRESH)
        delete(KEY_USER)
    }

    private fun withBaseQuery(account: String, block: (CFMutableDictionaryRef) -> Unit) {
        val serviceRef = CFBridgingRetain(service)
        val accountRef = CFBridgingRetain(account)
        val query = CFDictionaryCreateMutable(
            null,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        ) ?: run {
            if (serviceRef != null) CFRelease(serviceRef)
            if (accountRef != null) CFRelease(accountRef)
            return
        }
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, serviceRef)
            CFDictionaryAddValue(query, kSecAttrAccount, accountRef)
            block(query)
        } finally {
            CFRelease(query)
            if (serviceRef != null) CFRelease(serviceRef)
            if (accountRef != null) CFRelease(accountRef)
        }
    }

    private fun write(account: String, value: String) {
        delete(account)
        val nsValue = NSString.create(string = value)
        val data = nsValue.dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val dataRef = CFBridgingRetain(data)
        try {
            withBaseQuery(account) { query ->
                CFDictionaryAddValue(query, kSecValueData, dataRef)
                CFDictionaryAddValue(
                    query,
                    kSecAttrAccessible,
                    kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                )
                SecItemAdd(query as CFDictionaryRef, null)
            }
        } finally {
            if (dataRef != null) CFRelease(dataRef)
        }
    }

    private fun read(account: String): String? = memScoped {
        var output: String? = null
        withBaseQuery(account) { query ->
            CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
            val result = alloc<CFTypeRefVar>()
            val status = SecItemCopyMatching(query as CFDictionaryRef, result.ptr)
            if (status == errSecSuccess) {
                val data = CFBridgingRelease(result.value) as? NSData
                output = data?.let { NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString() }
            }
        }
        output
    }

    private fun delete(account: String) {
        withBaseQuery(account) { query ->
            SecItemDelete(query as CFDictionaryRef)
        }
    }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_USER = "user_json"
        const val KEY_DEVICE_ID = "device_id"
    }
}

actual fun createPlatformTokenStore(): SecureTokenStore = AppleKeychainTokenStore()
