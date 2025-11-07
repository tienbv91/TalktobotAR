package com.ai.talktobotar.core.contracts.media

data class Anchor(val xPx: Int, val yPx: Int, val scale: Float)

interface SceneModelControllerPort {
    fun swap(path: String)
    fun rotateY(deg: Float)
    fun lookAt(x: Float, y: Float, z: Float)
    fun goTo(x: Float, y: Float, z: Float, ms: Long)
    fun jump(h: Float, ms: Long)
    fun dodge(d: Float, ms: Long, left: Boolean)
}