package com.sixeyes.client.util.render

import com.mojang.renderpearl.api.GpuFormat
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import com.mojang.renderpearl.api.vertex.VertexFormat
import net.minecraft.client.renderer.BindGroupLayouts
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier

object VulkanShapePipelines {
    val RECT_SDF_FORMAT: VertexFormat by lazy {
        VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.RG16_SINT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .addAttribute("UV3", GpuFormat.RG32_FLOAT)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .build()
    }

    private fun sixeyes(path: String) = Identifier.fromNamespaceAndPath("sixeyes", path)

    val RECT_SDF: RenderPipeline by lazy {
        val pipeline = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(sixeyes("pipeline/rect_sdf"))
            .withVertexShader(sixeyes("core/rect_sdf"))
            .withFragmentShader(sixeyes("core/rect_sdf"))
            .withVertexBinding(0, RECT_SDF_FORMAT)
            .build()
        RenderPipelines.register(pipeline)
        pipeline
    }

    /**
     * Textured variant of [RECT_SDF]: samples the HUD backdrop blur texture
     * (bound via [BindGroupLayouts.SAMPLER0]) inside the rounded SDF mask,
     * enabling real frosted glass in the deferred GUI render path.
     */
    val RECT_SDF_TEXTURED: RenderPipeline by lazy {
        val pipeline = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(sixeyes("pipeline/rect_sdf_textured"))
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexShader(sixeyes("core/rect_sdf_textured"))
            .withFragmentShader(sixeyes("core/rect_sdf_textured"))
            .withVertexBinding(0, RECT_SDF_FORMAT)
            .build()
        RenderPipelines.register(pipeline)
        pipeline
    }

    /**
     * Single-draw replacement for the stacked bloom shells: exponential
     * distance falloff around the rounded rect, reusing the base SDF vertex
     * shader. The border width slot carries the glow spread.
     */
    val RECT_SDF_GLOW: RenderPipeline by lazy {
        val pipeline = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(sixeyes("pipeline/rect_sdf_glow"))
            .withVertexShader(sixeyes("core/rect_sdf"))
            .withFragmentShader(sixeyes("core/rect_sdf_glow"))
            .withVertexBinding(0, RECT_SDF_FORMAT)
            .build()
        RenderPipelines.register(pipeline)
        pipeline
    }

    val CORNER_SDF: RenderPipeline by lazy {
        val pipeline = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
            .withLocation(sixeyes("pipeline/corner_sdf"))
            .withFragmentShader(sixeyes("core/corner_sdf"))
            .build()
        RenderPipelines.register(pipeline)
        pipeline
    }

    fun init() {
        RECT_SDF
        RECT_SDF_TEXTURED
        RECT_SDF_GLOW
        CORNER_SDF
    }
}
