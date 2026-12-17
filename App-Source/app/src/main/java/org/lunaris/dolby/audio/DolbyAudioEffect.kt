/*
 * Copyright (C) 2023-24 Paranoid Android
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.audio

import android.media.audiofx.AudioEffect
import org.lunaris.dolby.DolbyConstants
import org.lunaris.dolby.DolbyConstants.DsParam
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.UUID

/**
 * Thin, failure-tolerant bridge to the vendor DAP effect.
 *
 * HyperOS 4 exposes the hardware DAP as a direct-offload effect
 * (46d279d9-...) instead of only the older proxy DAP type (ec7178ec-...).
 * Resolve the descriptor at runtime and try the type reported by the audio
 * framework first, then the known compatibility types. A missing or busy DAP
 * must never crash the UI: all calls become no-ops when the effect cannot be
 * opened.
 */
class DolbyAudioEffect(
    private val priority: Int,
    private val audioSession: Int
) {

    private val openLock = Any()
    @Volatile private var openAttempted = false
    @Volatile private var audioEffect: AudioEffect? = null

    /**
     * Opening an AudioEffect performs a binder transaction. Repository
     * construction happens on the UI thread, so defer the open until the first
     * real DAP call (which the app performs on an IO/worker thread).
     */
    private fun ensureOpened(): AudioEffect? {
        audioEffect?.let { return it }
        if (openAttempted) return null
        synchronized(openLock) {
            if (!openAttempted) {
                openAttempted = true
                audioEffect = openEffect(priority, audioSession)
            }
            return audioEffect
        }
    }

    val isAvailable: Boolean
        get() = ensureOpened() != null

    var dsOn: Boolean
        get() = try {
            ensureOpened()?.enabled ?: false
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "read enabled failed: ${e.message}")
            false
        }
        set(value) {
            val effect = ensureOpened() ?: return
            setIntParam(EFFECT_PARAM_ENABLE, if (value) 1 else 0)
            try {
                effect.setEnabled(value)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "setEnabled failed: ${e.message}")
            }
        }

    var profile: Int
        get() = if (ensureOpened() == null) 0 else getIntParam(EFFECT_PARAM_PROFILE)
        set(value) {
            if (ensureOpened() != null) {
                setIntParam(EFFECT_PARAM_PROFILE, value)
            }
        }

    fun hasControl(): Boolean {
        val effect = ensureOpened() ?: return false
        return try {
            effect.hasControl()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "hasControl failed: ${e.message}")
            false
        }
    }

    fun release() {
        try {
            audioEffect?.release()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "release failed: ${e.message}")
        } finally {
            audioEffect = null
        }
    }

    fun resetProfileSpecificSettings(profile: Int = this.profile) {
        if (ensureOpened() == null) return
        DolbyConstants.dlog(TAG, "resetProfileSpecificSettings: profile=$profile")
        setIntParam(EFFECT_PARAM_RESET_PROFILE_SETTINGS, profile)
    }

    fun setDapParameter(param: DsParam, values: IntArray, profile: Int = this.profile) {
        if (ensureOpened() == null || values.isEmpty()) return
        DolbyConstants.dlog(TAG, "setDapParameter: profile=$profile param=$param")
        val length = values.size
        val buf = ByteArray((length + 4) * 4)
        int32ToByteArray(EFFECT_PARAM_SET_PROFILE_PARAMETER, buf, 0)
        int32ToByteArray(length + 1, buf, 4)
        int32ToByteArray(profile, buf, 8)
        int32ToByteArray(param.id, buf, 12)
        int32ArrayToByteArray(values, buf, 16)
        val status = setParameterRaw(EFFECT_PARAM_CPDP_VALUES, buf)
        if (status < 0) {
            DolbyConstants.dlog(TAG, "setDapParameter failed: status=$status param=$param")
        }
    }

    fun setDapParameter(param: DsParam, enable: Boolean, profile: Int = this.profile) =
        setDapParameter(param, intArrayOf(if (enable) 1 else 0), profile)

    fun setDapParameter(param: DsParam, value: Int, profile: Int = this.profile) =
        setDapParameter(param, intArrayOf(value), profile)

    fun getDapParameter(param: DsParam, profile: Int = this.profile): IntArray {
        val empty = IntArray(param.length)
        if (ensureOpened() == null) return empty
        DolbyConstants.dlog(TAG, "getDapParameter: profile=$profile param=$param")
        val length = param.length
        val buf = ByteArray((length + 2) * 4)
        val p = (param.id shl 16) + (profile shl 8) + EFFECT_PARAM_GET_PROFILE_PARAMETER
        val status = getParameterRaw(p, buf)
        if (status < 0) {
            DolbyConstants.dlog(TAG, "getDapParameter failed: status=$status param=$param")
            return empty
        }
        return byteArrayToInt32Array(buf, length)
    }

    fun getDapParameterBool(param: DsParam, profile: Int = this.profile): Boolean =
        getDapParameter(param, profile).firstOrNull() == 1

    fun getDapParameterInt(param: DsParam, profile: Int = this.profile): Int =
        getDapParameter(param, profile).firstOrNull() ?: 0

    /**
     * Read an arbitrary DAP parameter ID. Returns null when the effect is
     * unavailable or the HAL rejects the ID. Used by the Tuning Lab probe;
     * never throw at the UI.
     */
    fun getRawDapParameter(paramId: Int, profile: Int = this.profile): Int? {
        if (ensureOpened() == null) return null
        DolbyConstants.dlog(TAG, "getRawDapParameter: profile=$profile paramId=$paramId")
        val buf = ByteArray(12)
        val p = (paramId shl 16) + (profile shl 8) + EFFECT_PARAM_GET_PROFILE_PARAMETER
        val status = getParameterRaw(p, buf)
        if (status < 0) return null
        return byteArrayToInt32(buf)
    }

    /**
     * Write an arbitrary DAP parameter ID. Same wire format as the typed
     * setters. Returns false when the HAL rejects the ID.
     */
    fun setRawDapParameter(paramId: Int, value: Int, profile: Int = this.profile): Boolean {
        if (ensureOpened() == null) return false
        DolbyConstants.dlog(TAG, "setRawDapParameter: profile=$profile paramId=$paramId value=$value")
        val buf = ByteArray(20)
        int32ToByteArray(EFFECT_PARAM_SET_PROFILE_PARAMETER, buf, 0)
        int32ToByteArray(2, buf, 4)
        int32ToByteArray(profile, buf, 8)
        int32ToByteArray(paramId, buf, 12)
        int32ToByteArray(value, buf, 16)
        return setParameterRaw(EFFECT_PARAM_CPDP_VALUES, buf) >= 0
    }

    private fun setIntParam(param: Int, value: Int) {
        if (ensureOpened() == null) return
        DolbyConstants.dlog(TAG, "setIntParam($param, $value)")
        val buf = ByteArray(12)
        int32ToByteArray(param, buf, 0)
        int32ToByteArray(1, buf, 4)
        int32ToByteArray(value, buf, 8)
        setParameterRaw(EFFECT_PARAM_CPDP_VALUES, buf)
    }

    private fun getIntParam(param: Int): Int {
        if (ensureOpened() == null) return 0
        val buf = ByteArray(12)
        int32ToByteArray(param, buf, 0)
        val status = getParameterRaw(EFFECT_PARAM_CPDP_VALUES + param, buf)
        if (status < 0) return 0
        return byteArrayToInt32(buf).also {
            DolbyConstants.dlog(TAG, "getIntParam($param): $it")
        }
    }

    private fun setParameterRaw(param: Int, value: ByteArray): Int {
        val effect = ensureOpened() ?: return -1
        val method = setParameterMethod ?: return -1
        return try {
            method.invoke(effect, param, value) as? Int ?: -1
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "setParameter failed: ${e.message}")
            -1
        }
    }

    private fun getParameterRaw(param: Int, value: ByteArray): Int {
        val effect = ensureOpened() ?: return -1
        val method = getParameterMethod ?: return -1
        return try {
            method.invoke(effect, param, value) as? Int ?: -1
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "getParameter failed: ${e.message}")
            -1
        }
    }

    companion object {
        private const val TAG = "DolbyAudioEffect"

        private val IMPLEMENTATION_UUID = UUID.fromString("9d4921da-8225-4f29-aefa-39537a04bcaa")
        private val PROXY_TYPE_UUID = UUID.fromString("ec7178ec-e5e1-4432-a3f4-4657e6795210")
        private val DIRECT_OFFLOAD_TYPE_UUID = UUID.fromString("46d279d9-9be7-453d-9d7c-ef937f675587")

        private const val EFFECT_PARAM_ENABLE = 0
        private const val EFFECT_PARAM_CPDP_VALUES = 5
        private const val EFFECT_PARAM_PROFILE = 0xA000000
        private const val EFFECT_PARAM_SET_PROFILE_PARAMETER = 0x1000000
        private const val EFFECT_PARAM_GET_PROFILE_PARAMETER = 0x1000005
        private const val EFFECT_PARAM_RESET_PROFILE_SETTINGS = 0xC000000

        private val hiddenApiLock = Any()
        @Volatile private var hiddenApiPrepared = false

        private val setParameterMethod: Method? by lazy { findMethod("setParameter") }
        private val getParameterMethod: Method? by lazy { findMethod("getParameter") }

        private fun findMethod(name: String): Method? = runCatching {
            AudioEffect::class.java.getMethod(
                name,
                Int::class.javaPrimitiveType,
                ByteArray::class.java
            )
        }.getOrNull()

        private fun prepareHiddenApi() {
            if (hiddenApiPrepared) return
            synchronized(hiddenApiLock) {
                if (hiddenApiPrepared) return
                runCatching {
                    HiddenApiBypass.addHiddenApiExemptions("Landroid/media/audiofx/AudioEffect")
                }.onFailure {
                    DolbyConstants.dlog(TAG, "Hidden API exemption failed: ${it.message}")
                }
                hiddenApiPrepared = true
            }
        }

        private fun openEffect(priority: Int, audioSession: Int): AudioEffect? {
            prepareHiddenApi()
            val descriptor = runCatching {
                AudioEffect.queryEffects()?.firstOrNull { it.uuid == IMPLEMENTATION_UUID }
            }.getOrNull()

            // The proxy type is the stable control interface used by DAP
            // clients; the descriptor may report the direct-offload type on
            // HyperOS 4. Try the proxy first, then the descriptor and the
            // direct-offload compatibility type.
            val candidateTypes = linkedSetOf<UUID>().apply {
                add(PROXY_TYPE_UUID)
                descriptor?.type?.let(::add)
                add(DIRECT_OFFLOAD_TYPE_UUID)
            }

            for (type in candidateTypes) {
                try {
                    val constructor = AudioEffect::class.java.getDeclaredConstructor(
                        UUID::class.java,
                        UUID::class.java,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType
                    ).apply { isAccessible = true }
                    val effect = constructor.newInstance(
                        type,
                        IMPLEMENTATION_UUID,
                        priority,
                        audioSession
                    ) as AudioEffect
                    DolbyConstants.dlog(
                        TAG,
                        "Opened DAP type=$type${descriptor?.name?.let { " name=$it" } ?: ""}"
                    )
                    return effect
                } catch (e: Throwable) {
                    val cause = (e as? InvocationTargetException)?.targetException ?: e
                    DolbyConstants.dlog(TAG, "DAP type=$type unavailable: ${cause.message}")
                }
            }
            DolbyConstants.dlog(TAG, "No usable Dolby DAP effect found; running without controls")
            return null
        }

        private fun int32ToByteArray(value: Int, dst: ByteArray, index: Int) {
            var idx = index
            dst[idx++] = (value and 0xff).toByte()
            dst[idx++] = ((value ushr 8) and 0xff).toByte()
            dst[idx++] = ((value ushr 16) and 0xff).toByte()
            dst[idx++] = ((value ushr 24) and 0xff).toByte()
        }

        private fun byteArrayToInt32(ba: ByteArray): Int {
            if (ba.size < 4) return 0
            return ((ba[3].toInt() and 0xff) shl 24) or
                    ((ba[2].toInt() and 0xff) shl 16) or
                    ((ba[1].toInt() and 0xff) shl 8) or
                    (ba[0].toInt() and 0xff)
        }

        private fun int32ArrayToByteArray(src: IntArray, dst: ByteArray, index: Int) {
            var idx = index
            for (x in src) {
                dst[idx++] = (x and 0xff).toByte()
                dst[idx++] = ((x ushr 8) and 0xff).toByte()
                dst[idx++] = ((x ushr 16) and 0xff).toByte()
                dst[idx++] = ((x ushr 24) and 0xff).toByte()
            }
        }

        private fun byteArrayToInt32Array(ba: ByteArray, dstLength: Int): IntArray {
            val srcLength = ba.size shr 2
            val dst = IntArray(dstLength.coerceAtMost(srcLength))
            for (i in dst.indices) {
                dst[i] = ((ba[i * 4 + 3].toInt() and 0xff) shl 24) or
                        ((ba[i * 4 + 2].toInt() and 0xff) shl 16) or
                        ((ba[i * 4 + 1].toInt() and 0xff) shl 8) or
                        (ba[i * 4].toInt() and 0xff)
            }
            return dst
        }
    }
}
