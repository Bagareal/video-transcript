package app.videotranscript

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast

/** An app the text can be sent to. A null package means "let the user pick any app". */
data class AiTarget(
    val id: String,
    val name: String,
    val packageName: String?,
)

object AiTargets {

    /** Above this size Android may refuse to hand the text to another app. */
    private const val MAX_SHARE_CHARS = 250_000

    private val all = listOf(
        AiTarget("claude", "Claude", "com.anthropic.claude"),
        AiTarget("chatgpt", "ChatGPT", "com.openai.chatgpt"),
        AiTarget("gemini", "Gemini", "com.google.android.apps.bard"),
        AiTarget("perplexity", "Perplexity", "ai.perplexity.app.android"),
        AiTarget("other", "Share to another app", null),
    )

    /** The targets installed on this device, plus the generic "another app" entry. */
    fun available(context: Context): List<AiTarget> = all.filter { target ->
        val pkg = target.packageName
        pkg == null || isInstalled(context, pkg)
    }

    @Suppress("DEPRECATION")
    private fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun open(context: Context, target: AiTarget, text: String) {
        if (text.length > MAX_SHARE_CHARS) {
            toast(context, "Too long to send to another app. Use Copy instead.")
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            if (target.packageName != null) {
                send.setPackage(target.packageName)
                context.startActivity(send)
            } else {
                context.startActivity(Intent.createChooser(send, "Open in"))
            }
        } catch (e: ActivityNotFoundException) {
            toast(context, "${target.name} is not available. Use Copy instead.")
        } catch (e: Exception) {
            toast(context, "Could not send the text. Use Copy instead.")
        }
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
