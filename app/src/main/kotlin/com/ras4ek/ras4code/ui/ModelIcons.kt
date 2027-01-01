package com.ras4ek.ras4code.ui

import androidx.annotation.DrawableRes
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ras4ek.ras4code.R

/** Brand mark shown to the left of a model in the picker. */
private data class ModelBrand(
    val label: String,
    val color: Color,
    val ink: Color = Color.White,
    @DrawableRes val icon: Int,
)

private val modelBrands: Map<String, ModelBrand> = mapOf(
    "opencode" to ModelBrand("OpenCode", Color(0xFF18181B), icon = R.drawable.ic_model_opencode),
    "deepseek" to ModelBrand("DeepSeek", Color(0xFF4D6BFE), icon = R.drawable.ic_model_deepseek),
    "openai" to ModelBrand("OpenAI", Color(0xFF10A37F), icon = R.drawable.ic_model_openai),
    "claude" to ModelBrand("Claude", Color(0xFFD97757), icon = R.drawable.ic_model_claude),
    "anthropic" to ModelBrand("Anthropic", Color(0xFFD97757), icon = R.drawable.ic_model_anthropic),
    "gemini" to ModelBrand("Gemini", Color(0xFF4285F4), icon = R.drawable.ic_model_gemini),
    "google" to ModelBrand("Google", Color(0xFF4285F4), icon = R.drawable.ic_model_google),
    "grok" to ModelBrand("Grok", Color(0xFF111827), icon = R.drawable.ic_model_grok),
    "xai" to ModelBrand("xAI", Color(0xFF111827), icon = R.drawable.ic_model_xai),
    "mistral" to ModelBrand("Mistral", Color(0xFFFF7000), icon = R.drawable.ic_model_mistral),
    "qwen" to ModelBrand("Qwen", Color(0xFF615CED), icon = R.drawable.ic_model_qwen),
    "kimi" to ModelBrand("Kimi", Color(0xFF2563EB), icon = R.drawable.ic_model_kimi),
    "zhipu" to ModelBrand("Z.ai", Color(0xFF3B5BFE), icon = R.drawable.ic_model_zhipu),
    "minimax" to ModelBrand("MiniMax", Color(0xFFE73562), icon = R.drawable.ic_model_minimax),
    "meta" to ModelBrand("Meta", Color(0xFF0866FF), icon = R.drawable.ic_model_meta),
    "openrouter" to ModelBrand("OpenRouter", Color(0xFF8B5CF6), icon = R.drawable.ic_model_openrouter),
    "ollama" to ModelBrand("Ollama", Color(0xFF1F2937), icon = R.drawable.ic_model_ollama),
    "groq" to ModelBrand("Groq", Color(0xFFF55036), icon = R.drawable.ic_model_groq),
    "perplexity" to ModelBrand("Perplexity", Color(0xFF20B8CD), icon = R.drawable.ic_model_perplexity),
    "copilot" to ModelBrand("GitHub Copilot", Color(0xFF24292F), icon = R.drawable.ic_model_copilot),
    "lmstudio" to ModelBrand("LM Studio", Color(0xFF7C3AED), icon = R.drawable.ic_model_lmstudio),
    "huggingface" to ModelBrand("Hugging Face", Color(0xFFFFD21E), Color(0xFF1F2937), R.drawable.ic_model_huggingface),
    "nvidia" to ModelBrand("NVIDIA", Color(0xFF76B900), icon = R.drawable.ic_model_nvidia),
    "cohere" to ModelBrand("Cohere", Color(0xFFFF7759), icon = R.drawable.ic_model_cohere),
    "baidu" to ModelBrand("Baidu", Color(0xFF2932E1), icon = R.drawable.ic_model_baidu),
    "doubao" to ModelBrand("Doubao", Color(0xFF325AB4), icon = R.drawable.ic_model_doubao),
    "hunyuan" to ModelBrand("Hunyuan", Color(0xFF0052D9), icon = R.drawable.ic_model_hunyuan),
    "stepfun" to ModelBrand("StepFun", Color(0xFF10AD6F), icon = R.drawable.ic_model_stepfun),
    "yi" to ModelBrand("Yi", Color(0xFFE62E2D), icon = R.drawable.ic_model_yi),
    "siliconcloud" to ModelBrand("SiliconCloud", Color(0xFF5B5BF5), icon = R.drawable.ic_model_siliconcloud),
    "cerebras" to ModelBrand("Cerebras", Color(0xFFF15A24), icon = R.drawable.ic_model_cerebras),
    "together" to ModelBrand("Together", Color(0xFF0F6FFF), icon = R.drawable.ic_model_together),
    "fireworks" to ModelBrand("Fireworks", Color(0xFF5B21B6), icon = R.drawable.ic_model_fireworks),
    "vertexai" to ModelBrand("Vertex AI", Color(0xFF4285F4), icon = R.drawable.ic_model_vertexai),
    "bedrock" to ModelBrand("Bedrock", Color(0xFFF59E0B), Color(0xFF111827), R.drawable.ic_model_bedrock),
    "aws" to ModelBrand("AWS", Color(0xFF232F3E), icon = R.drawable.ic_model_aws),
    "azure" to ModelBrand("Azure", Color(0xFF0078D4), icon = R.drawable.ic_model_azure),
    "volcengine" to ModelBrand("Volcengine", Color(0xFF1664FF), icon = R.drawable.ic_model_volcengine),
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

/** Rounded brand badge with the provider/model logo; falls back to a coloured initial. */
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
    val color = brand?.color ?: fallbackPalette[(seed.hashCode() and 0x7fffffff) % fallbackPalette.size]
    val ink = brand?.ink ?: Color.White
    val icon = brand?.icon
    val accessibility = brand?.label ?: label.ifBlank { provider }
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(shape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                painterResource(icon),
                contentDescription = accessibility,
                tint = ink,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Text(
                seed.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = ink,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
