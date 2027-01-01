package com.ras4ek.ras4code.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ras4ek.ras4code.R

/** Brand mark shown to the left of a model in the picker. */
private data class ModelBrand(
    val label: String,
    @DrawableRes val icon: Int,
    /** When set, the icon is drawn as a tinted vector on a solid tile (OpenCode). */
    val tint: Color? = null,
    val tile: Color? = null,
)

private val modelBrands: Map<String, ModelBrand> = mapOf(
    "opencode" to ModelBrand("OpenCode", R.drawable.ic_model_opencode, Color.White, Color(0xFF18181B)),
    "deepseek" to ModelBrand("DeepSeek", R.drawable.ic_brand_deepseek),
    "openai" to ModelBrand("OpenAI", R.drawable.ic_brand_openai),
    "claude" to ModelBrand("Claude", R.drawable.ic_brand_claude),
    "anthropic" to ModelBrand("Anthropic", R.drawable.ic_brand_anthropic),
    "gemini" to ModelBrand("Gemini", R.drawable.ic_brand_gemini),
    "google" to ModelBrand("Google", R.drawable.ic_brand_google),
    "grok" to ModelBrand("Grok", R.drawable.ic_brand_grok),
    "xai" to ModelBrand("xAI", R.drawable.ic_brand_xai),
    "mistral" to ModelBrand("Mistral", R.drawable.ic_brand_mistral),
    "qwen" to ModelBrand("Qwen", R.drawable.ic_brand_qwen),
    "kimi" to ModelBrand("Kimi", R.drawable.ic_brand_kimi),
    "zhipu" to ModelBrand("Z.ai", R.drawable.ic_brand_zhipu),
    "minimax" to ModelBrand("MiniMax", R.drawable.ic_brand_minimax),
    "meta" to ModelBrand("Meta", R.drawable.ic_brand_meta),
    "openrouter" to ModelBrand("OpenRouter", R.drawable.ic_brand_openrouter),
    "ollama" to ModelBrand("Ollama", R.drawable.ic_brand_ollama),
    "groq" to ModelBrand("Groq", R.drawable.ic_brand_groq),
    "perplexity" to ModelBrand("Perplexity", R.drawable.ic_brand_perplexity),
    "copilot" to ModelBrand("GitHub Copilot", R.drawable.ic_brand_copilot),
    "lmstudio" to ModelBrand("LM Studio", R.drawable.ic_brand_lmstudio),
    "huggingface" to ModelBrand("Hugging Face", R.drawable.ic_brand_huggingface),
    "nvidia" to ModelBrand("NVIDIA", R.drawable.ic_brand_nvidia),
    "cohere" to ModelBrand("Cohere", R.drawable.ic_brand_cohere),
    "baidu" to ModelBrand("Baidu", R.drawable.ic_brand_baidu),
    "doubao" to ModelBrand("Doubao", R.drawable.ic_brand_doubao),
    "hunyuan" to ModelBrand("Hunyuan", R.drawable.ic_brand_hunyuan),
    "stepfun" to ModelBrand("StepFun", R.drawable.ic_brand_stepfun),
    "yi" to ModelBrand("Yi", R.drawable.ic_brand_yi),
    "siliconcloud" to ModelBrand("SiliconCloud", R.drawable.ic_brand_siliconcloud),
    "cerebras" to ModelBrand("Cerebras", R.drawable.ic_brand_cerebras),
    "together" to ModelBrand("Together", R.drawable.ic_brand_together),
    "fireworks" to ModelBrand("Fireworks", R.drawable.ic_brand_fireworks),
    "vertexai" to ModelBrand("Vertex AI", R.drawable.ic_brand_vertexai),
    "bedrock" to ModelBrand("Bedrock", R.drawable.ic_brand_bedrock),
    "aws" to ModelBrand("AWS", R.drawable.ic_brand_aws),
    "azure" to ModelBrand("Azure", R.drawable.ic_brand_azure),
    "volcengine" to ModelBrand("Volcengine", R.drawable.ic_brand_volcengine),
)

private val fallbackPalette = listOf(
    Color(0xFF0F766E), Color(0xFF7C3AED), Color(0xFFB45309), Color(0xFFBE123C),
    Color(0xFF1D4ED8), Color(0xFF047857), Color(0xFF6D28D9), Color(0xFFC2410C),
)

private val openAiNumber = Regex("(^|[^a-z0-9])(gpt|o1|o3|o4)([^a-z0-9]|$)")

private fun brandKey(provider: String, id: String, name: String): String? {
    val model = (id + " " + name).lowercase()
    val p = provider.lowercase()
    fun has(vararg words: String) = words.any { model.contains(it) }
    val fromModel = when {
        has("deepseek") -> "deepseek"
        has("claude", "sonnet", "opus", "haiku", "anthropic") -> "claude"
        openAiNumber.containsMatchIn(model) || has("openai", "chatgpt", "codex", "davinci") -> "openai"
        has("gemini", "gemma") -> "gemini"
        has("grok", "xai", "x-ai") -> "grok"
        has("mistral", "codestral", "devstral", "magistral", "mixtral", "pixtral") -> "mistral"
        has("qwen", "qwq", "alibaba") -> "qwen"
        has("kimi", "moonshot") -> "kimi"
        has("glm", "zhipu", "chatglm", "z-ai") -> "zhipu"
        has("minimax", "abab") -> "minimax"
        has("llama", "meta-llama") -> "meta"
        has("perplexity", "sonar") -> "perplexity"
        has("copilot") -> "copilot"
        has("lmstudio", "lm-studio", "lm studio") -> "lmstudio"
        has("huggingface", "hugging face", "hf.co") -> "huggingface"
        has("nvidia", "nemotron") -> "nvidia"
        has("cohere", "command-r") -> "cohere"
        has("baidu", "ernie") -> "baidu"
        has("doubao", "bytedance") -> "doubao"
        has("hunyuan") -> "hunyuan"
        has("stepfun", "step-2", "step-3", "step-1") -> "stepfun"
        has("01-ai") || Regex("(^|[^a-z0-9])yi([^a-z0-9]|$)").containsMatchIn(model) -> "yi"
        has("siliconcloud", "siliconflow") -> "siliconcloud"
        has("cerebras") -> "cerebras"
        has("fireworks") -> "fireworks"
        has("vertexai", "vertex ai") -> "vertexai"
        has("bedrock") -> "bedrock"
        has("azure") -> "azure"
        has("volcengine", "volc engine") -> "volcengine"
        else -> null
    }
    if (fromModel != null) return fromModel
    return when {
        p.contains("opencode") || p.contains("console") -> "opencode"
        p.contains("deepseek") -> "deepseek"
        p.contains("anthropic") || p.contains("claude") -> "anthropic"
        p.contains("openai") || p.contains("codex") -> "openai"
        p.contains("google") || p.contains("gemini") -> "google"
        p.contains("xai") || p.contains("x-ai") || p == "x" -> "xai"
        p.contains("mistral") -> "mistral"
        p.contains("alibaba") || p.contains("qwen") -> "qwen"
        p.contains("moonshot") || p.contains("kimi") -> "kimi"
        p.contains("zhipu") || p.contains("z-ai") || p.contains("zai") -> "zhipu"
        p.contains("minimax") -> "minimax"
        p.contains("meta") -> "meta"
        p.contains("openrouter") -> "openrouter"
        p.contains("ollama") -> "ollama"
        p.contains("groq") -> "groq"
        p.contains("perplexity") -> "perplexity"
        p.contains("github") || p.contains("copilot") -> "copilot"
        p.contains("lmstudio") || p.contains("lm studio") -> "lmstudio"
        p.contains("hugging") -> "huggingface"
        p.contains("nvidia") -> "nvidia"
        p.contains("cohere") -> "cohere"
        p.contains("baidu") -> "baidu"
        p.contains("doubao") || p.contains("bytedance") -> "doubao"
        p.contains("tencent") || p.contains("hunyuan") -> "hunyuan"
        p.contains("stepfun") -> "stepfun"
        p.contains("silicon") -> "siliconcloud"
        p.contains("cerebras") -> "cerebras"
        p.contains("together") -> "together"
        p.contains("fireworks") -> "fireworks"
        p.contains("vertex") -> "vertexai"
        p.contains("bedrock") -> "bedrock"
        p.contains("azure") -> "azure"
        p.contains("volc") -> "volcengine"
        p.contains("amazon") || p.contains("aws") -> "aws"
        else -> null
    }
}

/** Rounded badge with the ready-made brand logo; falls back to a coloured model initial. */
@Composable
fun ModelBadge(
    provider: String,
    id: String,
    name: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val brand = remember(provider, id, name) { brandKey(provider, id, name)?.let { modelBrands[it] } }
    val seed = name.trim().ifBlank { provider.ifBlank { id } }
    val fallbackColor = fallbackPalette[(seed.hashCode() and 0x7fffffff) % fallbackPalette.size]
    val accessibility = brand?.label ?: label.ifBlank { provider }
    val shape = RoundedCornerShape(10.dp)
    val tile = brand?.tile ?: if (brand != null) Color(0xFFF8FAFC) else fallbackColor
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(shape)
            .background(tile)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (brand == null) {
            Text(
                seed.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        } else if (brand.tint != null) {
            Icon(
                painterResource(brand.icon),
                contentDescription = accessibility,
                tint = brand.tint,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Image(
                painterResource(brand.icon),
                contentDescription = accessibility,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}
