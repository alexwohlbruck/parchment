package app.parchment.components.map.streetview.panorama

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.TextureView
import app.parchment.lib.streetview.CameraModel
import app.parchment.lib.streetview.CameraType
import app.parchment.lib.streetview.Rotation
import app.parchment.lib.streetview.StreetView
import app.parchment.lib.streetview.verticalFov
import java.nio.ByteBuffer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/** One image to draw: its texture, camera model and world-to-camera rotation, seen through [view] at [opacity]. */
data class PanoramaLayer(val texture: String, val model: CameraModel, val rotation: Rotation, val view: StreetView, val opacity: Float = 1f)

private const val EGL_OPENGL_ES3_BIT = 0x40
private const val TAG = "Panorama"

private const val VERTEX = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vNdc;
void main() { vNdc = aPos; gl_Position = vec4(aPos, 0.0, 1.0); }
"""

// mapillary-js's spherical, perspective_distorted and fisheye fragment shaders, with the view ray built per pixel.
private const val FRAGMENT = """#version 300 es
precision highp float;
in vec2 vNdc;
out vec4 color;
uniform sampler2D uTex;
uniform int uType;
uniform float uFocal;
uniform float uK1;
uniform float uK2;
uniform float uScaleX;
uniform float uScaleY;
uniform float uPeak;
uniform float uLod;
uniform float uOpacity;
uniform mat3 uRay;
void main() {
  vec3 c = uRay * vec3(vNdc, 1.0);
  vec2 uv;
  bool inside = true;
  if (uType == 0) {
    float lon = atan(c.x, c.z);
    float lat = asin(clamp(-c.y / length(c), -1.0, 1.0));
    uv = vec2(0.5 + lon / 6.28318530718, 0.5 - lat / 3.14159265359);
  } else if (uType == 1) {
    if (c.z <= 0.0) inside = false;
    float x = c.x / c.z;
    float y = c.y / c.z;
    float r2 = x * x + y * y;
    if (uPeak > 0.0 && r2 > uPeak * uPeak) r2 = uPeak * uPeak;
    float d = 1.0 + uK1 * r2 + uK2 * r2 * r2;
    uv = vec2(uScaleX * uFocal * d * x + 0.5, uScaleY * uFocal * d * y + 0.5);
  } else {
    float r = length(c.xy);
    float theta = atan(r, c.z);
    if (uPeak > 0.0 && theta > uPeak) theta = uPeak;
    float t2 = theta * theta;
    float thetaD = theta * (1.0 + t2 * (uK1 + t2 * uK2));
    float s = r < 1e-9 ? uFocal : uFocal * thetaD / r;
    uv = vec2(uScaleX * s * c.x + 0.5, uScaleY * s * c.y + 0.5);
  }
  if (uType != 0 && (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0)) inside = false;
  // A panorama's seam would take the coarsest mip from the jump in u, so its level is chosen up front.
  vec3 rgb = inside ? (uType == 0 ? textureLod(uTex, uv, uLod).rgb : texture(uTex, uv).rgb) : vec3(0.0);
  color = vec4(rgb, uOpacity);
}
"""

/**
 * Draws [PanoramaLayer]s into a [TextureView] on its own EGL context and thread, only when asked: a gesture, an
 * animation frame or a texture arriving. Textures are uploaded by key and freed when no longer kept.
 */
class PanoramaRenderer : TextureView.SurfaceTextureListener {
    private val thread = HandlerThread("panorama").apply { start() }
    private val handler = Handler(thread.looper)
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var vbo = 0
    private var width = 1
    private var height = 1
    private val textures = mutableMapOf<String, Pair<Int, Int>>()
    private var pending = false
    @Volatile private var layers: List<PanoramaLayer> = emptyList()
    private val uniforms = mutableMapOf<String, Int>()

    /** The largest texture the device takes, once the context is up; 4096 until then. */
    @Volatile var maxTextureSize = 4096
        private set

    private val ready = CompletableDeferred<Unit>()

    /** Suspends until the GL context is up and textures can be loaded. */
    suspend fun awaitReady() = ready.await()

    fun draw(next: List<PanoramaLayer>) {
        layers = next
        requestRender()
    }

    /** Uploads [bitmap] as [key], recycling it, and returns once it can be drawn. */
    suspend fun load(key: String, bitmap: Bitmap) = suspendCancellableCoroutine { done ->
        handler.post {
            if (context != EGL14.EGL_NO_CONTEXT) {
                textures.remove(key)?.let { GLES30.glDeleteTextures(1, intArrayOf(it.first), 0) }
                val ids = IntArray(1)
                GLES30.glGenTextures(1, ids, 0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                textures[key] = ids[0] to bitmap.width
            }
            bitmap.recycle()
            if (done.isActive) done.resume(Unit)
        }
    }

    /** Frees every texture not in [keep]. */
    fun retain(keep: Set<String>) = handler.post {
        for (key in textures.keys - keep) textures.remove(key)?.let { GLES30.glDeleteTextures(1, intArrayOf(it.first), 0) }
    }

    fun release() {
        handler.post {
            teardown()
            thread.quitSafely()
        }
    }

    private fun requestRender() {
        handler.post {
            if (pending) return@post
            pending = true
            handler.post {
                pending = false
                drawNow()
            }
        }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
        handler.post {
            setup(texture)
            width = w
            height = h
            ready.complete(Unit)
            drawNow()
        }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) {
        handler.post {
            width = w
            height = h
            drawNow()
            handler.post { drawNow() }
        }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        handler.post { teardown() }
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    private fun setup(texture: SurfaceTexture) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        EGL14.eglInitialize(display, version, 0, version, 1)
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT, EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0)
        val config = configs[0] ?: run {
            Log.w(TAG, "No OpenGL ES 3 config")
            return
        }
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        surface = EGL14.eglCreateWindowSurface(display, config, texture, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(display, surface, surface, context)
        val max = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, max, 0)
        maxTextureSize = max[0].coerceAtLeast(2048)
        program = link(compile(GLES30.GL_VERTEX_SHADER, VERTEX), compile(GLES30.GL_FRAGMENT_SHADER, FRAGMENT))
        for (name in listOf("uTex", "uType", "uFocal", "uK1", "uK2", "uScaleX", "uScaleY", "uPeak", "uLod", "uOpacity", "uRay")) {
            uniforms[name] = GLES30.glGetUniformLocation(program, name)
        }
        val triangle = floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)
        val buffer = ByteBuffer.allocateDirect(triangle.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(triangle).also { it.position(0) }
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, triangle.size * 4, buffer, GLES30.GL_STATIC_DRAW)
    }

    private fun teardown() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        if (context != EGL14.EGL_NO_CONTEXT) {
            for ((id, _) in textures.values) GLES30.glDeleteTextures(1, intArrayOf(id), 0)
            textures.clear()
        }
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglTerminate(display)
        display = EGL14.EGL_NO_DISPLAY
        context = EGL14.EGL_NO_CONTEXT
        surface = EGL14.EGL_NO_SURFACE
    }

    private fun drawNow() {
        if (surface == EGL14.EGL_NO_SURFACE) return
        // The window surface takes a resize on its next buffer, so its own size is the one to draw at.
        val size = IntArray(2)
        EGL14.eglQuerySurface(display, surface, EGL14.EGL_WIDTH, size, 0)
        EGL14.eglQuerySurface(display, surface, EGL14.EGL_HEIGHT, size, 1)
        if (size[0] > 0 && size[1] > 0) {
            width = size[0]
            height = size[1]
        }
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(program)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        val aspect = width.toDouble() / height.coerceAtLeast(1)
        for (layer in layers) {
            val (texture, texWidth) = textures[layer.texture] ?: continue
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            val model = layer.model
            GLES30.glUniform1i(uniforms.getValue("uTex"), 0)
            GLES30.glUniform1i(uniforms.getValue("uType"), model.type.ordinal)
            GLES30.glUniform1f(uniforms.getValue("uFocal"), model.focal.toFloat())
            GLES30.glUniform1f(uniforms.getValue("uK1"), model.k1.toFloat())
            GLES30.glUniform1f(uniforms.getValue("uK2"), model.k2.toFloat())
            GLES30.glUniform1f(uniforms.getValue("uScaleX"), model.scaleX.toFloat())
            GLES30.glUniform1f(uniforms.getValue("uScaleY"), model.scaleY.toFloat())
            GLES30.glUniform1f(uniforms.getValue("uPeak"), model.radialPeak.toFloat())
            GLES30.glUniform1f(uniforms.getValue("uOpacity"), layer.opacity)
            val fov = Math.toRadians(verticalFov(layer.view.zoom))
            // Texels a pixel spans at the centre of the view, as the mip level.
            val lod = if (model.type == CameraType.Spherical) ln(max(texWidth * fov / (2 * PI * height), 1.0)) / ln(2.0) else 0.0
            GLES30.glUniform1f(uniforms.getValue("uLod"), lod.toFloat())
            GLES30.glUniformMatrix3fv(uniforms.getValue("uRay"), 1, false, rayMatrix(layer, aspect), 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }
        EGL14.eglSwapBuffers(display, surface)
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) Log.w(TAG, GLES30.glGetShaderInfoLog(shader))
        return shader
    }

    private fun link(vertex: Int, fragment: Int): Int {
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vertex)
        GLES30.glAttachShader(program, fragment)
        GLES30.glLinkProgram(program)
        return program
    }
}

/** The column-major matrix taking `(ndcX, ndcY, 1)` to the camera ray: the rotation times the view's right, up and forward. */
internal fun rayMatrix(layer: PanoramaLayer, aspect: Double): FloatArray {
    val h = Math.toRadians(layer.view.heading)
    val p = Math.toRadians(layer.view.pitch)
    val tanV = tan(Math.toRadians(verticalFov(layer.view.zoom) / 2))
    val tanH = tanV * aspect
    val columns = listOf(
        doubleArrayOf(cos(h) * tanH, -sin(h) * tanH, 0.0),
        doubleArrayOf(-sin(h) * sin(p) * tanV, -cos(h) * sin(p) * tanV, cos(p) * tanV),
        doubleArrayOf(sin(h) * cos(p), cos(h) * cos(p), sin(p)),
    )
    val m = layer.rotation.m
    return FloatArray(9).also { out ->
        for ((col, v) in columns.withIndex()) for (row in 0 until 3) {
            out[col * 3 + row] = (m[row * 3] * v[0] + m[row * 3 + 1] * v[1] + m[row * 3 + 2] * v[2]).toFloat()
        }
    }
}
