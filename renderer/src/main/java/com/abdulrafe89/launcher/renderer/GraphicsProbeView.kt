package com.abdulrafe89.launcher.renderer

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Creates a real Android EGL/GLES context and reports device capabilities; it does not render Minecraft. */
class GraphicsProbeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : GLSurfaceView(context, attrs) {
    data class Capabilities(
        val vendor: String,
        val renderer: String,
        val version: String,
        val maxTextureSize: Int,
        val extensions: Set<String>,
    ) {
        val supportsGles3: Boolean get() = Regex("OpenGL ES [3-9]\\.").containsMatchIn(version)
        val summary: String get() = "${version} · ${renderer} · max texture ${maxTextureSize}"
    }

    fun interface Listener { fun onCapabilities(capabilities: Capabilities) }

    @Volatile var listener: Listener? = null
    private val hasContext = AtomicBoolean(false)

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = false
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                hasContext.set(true)
                GLES20.glClearColor(0.035f, 0.085f, 0.05f, 1f)
                val maxTexture = IntArray(1)
                GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexture, 0)
                val extText = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
                val result = Capabilities(
                    vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty(),
                    renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty(),
                    version = GLES20.glGetString(GLES20.GL_VERSION).orEmpty(),
                    maxTextureSize = maxTexture[0],
                    extensions = extText.split(Regex("\\s+")).filter(String::isNotBlank).toSet(),
                )
                post { listener?.onCapabilities(result) }
            }

            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                GLES20.glViewport(0, 0, width, height)
            }

            override fun onDrawFrame(gl: GL10?) {
                // This view is for a GPU context check only. It intentionally does not fake a Minecraft scene.
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            }
        })
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun requestProbe() {
        if (hasContext.get()) requestRender()
    }
}
