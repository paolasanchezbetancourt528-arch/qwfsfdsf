package com.e3.promptlib

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast

/** Widget de pantalla de inicio: toca un prompt favorito y se copia al portapapeles. */
class PromptWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Repo.init(context)
        for (id in ids) manager.updateAppWidget(id, build(context))
    }

    companion object {
        private val SLOTS = intArrayOf(R.id.w1, R.id.w2, R.id.w3, R.id.w4, R.id.w5)

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, PromptWidget::class.java))
            if (ids.isEmpty()) return
            val v = build(ctx)
            for (id in ids) mgr.updateAppWidget(id, v)
        }

        private fun build(ctx: Context): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_prompts)
            val all = Repo.lib.value.prompts.filter { !it.purged && !it.trashed && !it.locked }
            val favs = all.filter { it.fav }.sortedByDescending { it.uses }
            val pick = (favs + all.filter { !it.fav }.sortedByDescending { it.uses }).take(SLOTS.size)
            rv.setTextViewText(R.id.wTitle, if (favs.isNotEmpty()) "Prompts favoritos" else "Más usados")
            for ((i, slot) in SLOTS.withIndex()) {
                val p = pick.getOrNull(i)
                if (p == null) {
                    rv.setViewVisibility(slot, android.view.View.GONE)
                } else {
                    rv.setViewVisibility(slot, android.view.View.VISIBLE)
                    rv.setTextViewText(slot, p.title.ifBlank { "Sin título" })
                    val it = Intent(ctx, CopyActivity::class.java).putExtra(CopyActivity.EXTRA_ID, p.id)
                    it.action = "copy-" + p.id
                    val pi = PendingIntent.getActivity(ctx, p.id.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    rv.setOnClickPendingIntent(slot, pi)
                }
            }
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            rv.setOnClickPendingIntent(R.id.wTitle, open)
            return rv
        }
    }
}

/** Actividad transparente: copia el prompt (Android solo deja copiar con una ventana en primer plano). */
class CopyActivity : Activity() {
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(applicationContext)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || done) return
        done = true
        val id = intent.getStringExtra(EXTRA_ID) ?: ""
        val p = Repo.lib.value.prompts.firstOrNull { it.id == id && !it.purged && !it.trashed && !it.locked }
        if (p == null) {
            Toast.makeText(this, "Ese prompt ya no existe", Toast.LENGTH_SHORT).show()
        } else if (Vars.of(p.text).isNotEmpty()) {
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_FILL, p.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } else {
            Clip.copy(this, p.text)
            Repo.incUses(p.id)
            Repo.flush()
            Toast.makeText(this, "Copiado: " + p.title, Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        const val EXTRA_ID = "prompt_id"
    }
}
