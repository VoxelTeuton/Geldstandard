package de.teutonstudio.zentralbank.grafik

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

private fun scaled(a: Scale, b: Scale) = Scale(a.x*b.x, a.y*b.y, a.z*b.z)

@Stable
internal class SceneScope(val engine: Engine, val modelLoader: ModelLoader,
                          val parentNode: GeometryNode = GeometryNode(null)) {
    val materialLoader get() = engine.materialLoader

    @Composable
    fun NodeLifecycle(node: GeometryNode, content: (@Composable SceneScope.() -> Unit)? = null) {
        DisposableEffect(engine, node, parentNode) {
            engine.attach(node, parentNode.id.takeIf { engine.nodes.containsKey(it) } ?: 0)
            onDispose { engine.detach(node) }
        }
        SideEffect { engine.changed(node) }
        if (content != null) remember(node) { SceneScope(engine, modelLoader, node) }.content()
    }

    @Composable
    fun Node(position: Position = Position(), rotation: Rotation = Rotation(), scale: Scale = Scale(1f),
             content: @Composable SceneScope.() -> Unit) {
        val n = remember { GeometryNode(null) }
        SideEffect {
            n.position = position
            n.rotation = rotation
            n.scale = scale
        }
        NodeLifecycle(n, content)
    }

    @Composable
    private fun primitive(kind: Int, sides: Int, stacks: Int, material: MaterialInstance,
                          position: Position, rotation: Rotation, scale: Scale,
                          apply: GeometryNode.() -> Unit) {
        val n = remember(material, kind, sides, stacks) {
            val shape = engine.primitives.getOrPut(Triple(kind, sides, stacks)) { Geometry(kind, sides, stacks) }
            GeometryNode(shape, material).apply(apply)
        }
        SideEffect {
            n.position = position
            n.rotation = rotation
            n.scale = scale
        }
        NodeLifecycle(n)
    }

    @Composable
    fun CubeNode(size: Size, materialInstance: MaterialInstance,
                 position: Position = Position(), rotation: Rotation = Rotation(),
                 scale: Scale = Scale(1f), center: Position = Position(),
                 apply: GeometryNode.() -> Unit = {}) {
        if (center != Position()) {
            Node(position, rotation, scale) {
                primitive(2, 0, 0, materialInstance, center, Rotation(), size, apply)
            }
        } else primitive(2, 0, 0, materialInstance, position, rotation, scaled(size, scale), apply)
    }
    @Composable
    fun CylinderNode(radius: Float, height: Float, sideCount: Int, materialInstance: MaterialInstance,
                     position: Position = Position(), rotation: Rotation = Rotation(), scale: Scale = Scale(1f),
                     apply: GeometryNode.() -> Unit = {}) =
        primitive(3, sideCount, 0, materialInstance, position, rotation, scaled(Scale(radius,height,radius), scale), apply)

    @Composable
    fun SphereNode(radius: Float, stacks: Int, slices: Int, materialInstance: MaterialInstance,
                   position: Position = Position(), rotation: Rotation = Rotation(), scale: Scale = Scale(1f),
                   apply: GeometryNode.() -> Unit = {}) =
        primitive(4, slices, stacks, materialInstance, position, rotation, scaled(scale, Scale(radius)), apply)

    @Composable
    fun ModelNode(model: Geometry?, position: Position, scale: Scale, autoAnimate: Boolean,
                  apply: GeometryNode.(Float) -> Unit = {}) {
        if (model == null) return
        val node = remember(model, autoAnimate) {
            GeometryNode(model, MaterialInstance(Shader.MODEL)).apply {
                time = if (autoAnimate) -1f else 0f
                apply(model.duration)
            }
        }
        SideEffect {
            node.position = position
            node.scale = scale
        }
        NodeLifecycle(node)
    }

    @Composable
    fun Particles(type: Shader, position: Position, phase: Float, range: Float = 0f, yaw: Float = 0f) {
        val n = remember(type, phase, range) {
            val shape = engine.primitives.getOrPut(Triple(4,7,5)) { Geometry(4,7,5) }
            GeometryNode(shape, MaterialInstance(type, metallic = phase, roughness = range)).apply { time = -1f }
        }
        SideEffect {
            n.position = position
            n.rotation = Rotation(y = yaw)
        }
        NodeLifecycle(n)
    }

    @Composable
    fun Spotlight(position: Position, range: Float, intensity: Float) {
        val n = remember(range, intensity) {
            GeometryNode(null, MaterialInstance(Shader.SPOT, metallic = range, roughness = intensity))
        }
        SideEffect { n.position = position }
        NodeLifecycle(n)
    }
}
