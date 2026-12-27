package com.e3.promptlib

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity

sealed interface Launch {
    data class Share(val text: String, val subject: String) : Launch
    data class Fill(val id: String) : Launch
}

class MainActivity : FragmentActivity() {
    val launch = mutableStateOf<Launch?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(applicationContext)
        Repo.init(applicationContext)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            PromptTheme {
                App(this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i == null) return
        val fill = i.getStringExtra(EXTRA_FILL)
        if (fill != null) {
            launch.value = Launch.Fill(fill)
            i.removeExtra(EXTRA_FILL)
            return
        }
        if (i.action == Intent.ACTION_SEND && i.type?.startsWith("text/") == true) {
            val t = i.getStringExtra(Intent.EXTRA_TEXT) ?: ""
            if (t.isNotBlank()) {
                launch.value = Launch.Share(t, i.getStringExtra(Intent.EXTRA_SUBJECT) ?: "")
                i.action = null
            }
        }
    }

    override fun onStop() {
        super.onStop()
        Repo.flush()
    }

    companion object {
        const val EXTRA_FILL = "fill_prompt_id"
    }
}
