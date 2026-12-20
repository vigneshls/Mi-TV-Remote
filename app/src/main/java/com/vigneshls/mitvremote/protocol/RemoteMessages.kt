package com.vigneshls.mitvremote.protocol

/**
 * Control messages sent on port 6466. Field numbers follow remotemessage.proto:
 * RemoteMessage { 1 remote_configure, 2 remote_set_active, 3 remote_error, 8 remote_ping_request,
 * 9 remote_ping_response, 10 remote_key_inject, 40 remote_start, 50 remote_set_volume_level,
 * 90 remote_app_link_launch_request }.
 */
object Remote {
    const val F_CONFIGURE = 1
    const val F_SET_ACTIVE = 2
    const val F_ERROR = 3
    const val F_PING_REQUEST = 8
    const val F_PING_RESPONSE = 9
    const val F_KEY_INJECT = 10
    const val F_START = 40
    const val F_SET_VOLUME_LEVEL = 50
    const val F_APP_LINK_LAUNCH = 90

    /** Feature bits announced to the TV (same set as the androidtvremote2 library). */
    const val FEATURE_PING = 1
    const val FEATURE_KEY = 2
    const val FEATURE_IME = 4
    const val FEATURE_POWER = 32
    const val FEATURE_VOLUME = 64
    const val FEATURE_APP_LINK = 512
    const val FEATURES = FEATURE_PING or FEATURE_KEY or FEATURE_POWER or FEATURE_VOLUME or FEATURE_APP_LINK

    enum class Direction(val value: Int) { START_LONG(1), END_LONG(2), SHORT(3) }

    fun configure(features: Int = FEATURES, packageName: String = "atvremote", appVersion: String = "1.0.0"): ByteArray =
        ProtoWriter().message(F_CONFIGURE) {
            int(1, features)
            message(2) {
                int(3, 1)
                string(4, "1")
                string(5, packageName)
                string(6, appVersion)
            }
        }.toByteArray()

    fun setActive(features: Int = FEATURES): ByteArray =
        ProtoWriter().message(F_SET_ACTIVE) { int(1, features) }.toByteArray()

    fun pingResponse(val1: Int): ByteArray =
        ProtoWriter().message(F_PING_RESPONSE) { int(1, val1) }.toByteArray()

    fun keyInject(keyCode: Int, direction: Direction = Direction.SHORT): ByteArray =
        ProtoWriter().message(F_KEY_INJECT) { int(1, keyCode); int(2, direction.value) }.toByteArray()

    /**
     * Launch an app on the TV. A value without a URL scheme is treated as a package name and sent
     * as `market://launch?id=<package>`, the way the Google TV remote does it.
     */
    fun appLink(linkOrPackage: String): ByteArray =
        ProtoWriter().message(F_APP_LINK_LAUNCH) { string(1, normaliseAppLink(linkOrPackage)) }.toByteArray()

    fun normaliseAppLink(linkOrPackage: String): String {
        val v = linkOrPackage.trim()
        return if (Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(v)) v else "market://launch?id=$v"
    }

    sealed class Event {
        data class Configure(val features: Int, val model: String, val vendor: String) : Event()
        data class SetActive(val active: Int) : Event()
        data class Ping(val val1: Int) : Event()
        data class Start(val started: Boolean) : Event()
        data class Volume(val level: Int, val max: Int, val muted: Boolean) : Event()
        data class Error(val raw: ProtoMessage) : Event()
        data class Other(val fields: Set<Int>) : Event()
    }

    fun parse(bytes: ByteArray): Event {
        val m = ProtoMessage.parse(bytes)
        m.message(F_CONFIGURE)?.let { c ->
            val info = c.message(2)
            return Event.Configure(c.int(1), info?.string(1) ?: "", info?.string(2) ?: "")
        }
        m.message(F_SET_ACTIVE)?.let { return Event.SetActive(it.int(1)) }
        m.message(F_PING_REQUEST)?.let { return Event.Ping(it.int(1)) }
        m.message(F_START)?.let { return Event.Start(it.bool(1)) }
        m.message(F_SET_VOLUME_LEVEL)?.let { return Event.Volume(it.int(7), it.int(6), it.bool(8)) }
        m.message(F_ERROR)?.let { return Event.Error(it) }
        return Event.Other(m.fieldNumbers)
    }
}

/** Android KeyEvent key codes, which the protocol uses unchanged. */
object KeyCodes {
    const val HOME = 3
    const val BACK = 4
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val POWER = 26
    const val MENU = 82
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val VOLUME_MUTE = 164
    const val SETTINGS = 176
    const val TV_INPUT = 178
}
