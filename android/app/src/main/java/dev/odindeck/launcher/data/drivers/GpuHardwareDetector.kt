package dev.odindeck.launcher.data.drivers

import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GpuHardwareDetector
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        @Volatile
        private var cachedInfo: GpuHardwareInfo? = null

        fun detect(forceRefresh: Boolean = false): GpuHardwareInfo {
            if (!forceRefresh) {
                cachedInfo?.let { return it }
            }
            val eglProbe = probeEglRenderer()
            val renderer = eglProbe.first
            val vendor = eglProbe.second
            val glVersion = eglProbe.third
            val vulkanVersion = probeVulkanApiVersion()
            val info =
                GpuHardwareInfo(
                    vendor = vendor,
                    renderer = renderer,
                    glVersion = glVersion,
                    vulkanApiVersion = vulkanVersion,
                    vulkanDriverName = null,
                    family = classifyRenderer(renderer, vendor),
                )
            cachedInfo = info
            return info
        }

        private fun probeEglRenderer(): Triple<String, String, String> {
            var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
            var contextEgl: EGLContext = EGL14.EGL_NO_CONTEXT
            var surface: EGLSurface = EGL14.EGL_NO_SURFACE
            return runCatching {
                display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                if (display == EGL14.EGL_NO_DISPLAY) return Triple("", "", "")
                val version = IntArray(2)
                if (!EGL14.eglInitialize(display, version, 0, version, 1)) return Triple("", "", "")
                val config = chooseEglConfig(display) ?: return Triple("", "", "")
                val ctxAttrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                contextEgl = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttrs, 0)
                val surfAttrs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
                surface = EGL14.eglCreatePbufferSurface(display, config, surfAttrs, 0)
                if (contextEgl == EGL14.EGL_NO_CONTEXT || surface == EGL14.EGL_NO_SURFACE) {
                    return Triple("", "", "")
                }
                EGL14.eglMakeCurrent(display, surface, surface, contextEgl)
                val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
                val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty()
                val glVersion = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
                Triple(renderer, vendor, glVersion)
            }.getOrDefault(Triple("", "", "")).also {
                cleanupEgl(display, surface, contextEgl)
            }
        }

        private fun chooseEglConfig(display: EGLDisplay): EGLConfig? {
            val attribs =
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE,
                    EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE,
                    EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_NONE,
                )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            val ok = EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, numConfigs, 0)
            return if (ok && numConfigs[0] > 0) configs[0] else null
        }

        private fun cleanupEgl(
            display: EGLDisplay,
            surface: EGLSurface,
            contextEgl: EGLContext,
        ) {
            if (display == EGL14.EGL_NO_DISPLAY) return
            runCatching {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (contextEgl != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, contextEgl)
                EGL14.eglTerminate(display)
            }
        }

        private fun probeVulkanApiVersion(): String? =
            runCatching {
                val pm = context.packageManager
                val vulkanFeature =
                    pm.systemAvailableFeatures.firstOrNull {
                        it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
                    }
                val raw = vulkanFeature?.version ?: return null
                val major = (raw ushr 22) and 0x3FF
                val minor = (raw ushr 12) and 0x3FF
                val patch = raw and 0xFFF
                "$major.$minor.$patch"
            }.getOrNull()

        companion object {
            private val ADRENO_8XX_REGEX = Regex("Adreno\\s*\\(TM\\)\\s*8\\d{2}", RegexOption.IGNORE_CASE)
            private val ADRENO_7XX_REGEX = Regex("Adreno\\s*\\(TM\\)\\s*7\\d{2}", RegexOption.IGNORE_CASE)
            private val ADRENO_6XX_REGEX = Regex("Adreno\\s*\\(TM\\)\\s*6\\d{2}", RegexOption.IGNORE_CASE)
            private val MALI_REGEX = Regex("(Mali|Immortalis)", RegexOption.IGNORE_CASE)

            fun classifyRenderer(
                renderer: String,
                vendor: String = "",
            ): GpuFamily {
                val combined = "$renderer $vendor".trim()
                return when {
                    ADRENO_8XX_REGEX.containsMatchIn(combined) -> GpuFamily.ADRENO_8XX
                    ADRENO_7XX_REGEX.containsMatchIn(combined) -> GpuFamily.ADRENO_7XX
                    ADRENO_6XX_REGEX.containsMatchIn(combined) -> GpuFamily.ADRENO_6XX
                    MALI_REGEX.containsMatchIn(combined) -> GpuFamily.MALI
                    else -> GpuFamily.UNKNOWN
                }
            }
        }
    }
