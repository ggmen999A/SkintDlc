package com.sixeyes.module.modules.render.targetesp.impl

import com.sixeyes.module.modules.render.targetesp.TargetRenderContext
import com.sixeyes.module.modules.render.targetesp.TargetRenderer

class CombinedTargetRenderer : TargetRenderer {

    private val ground = GroundDiscRenderer()
    private val ring = ScanningRingRenderer()
    private val ghosts = GhostsTargetRenderer()

    override fun render(ctx: TargetRenderContext) {
        ground.render(ctx)
        ring.render(ctx)
        ghosts.render(ctx)
    }

    override fun reset() {
        ground.reset()
        ring.reset()
        ghosts.reset()
    }
}
