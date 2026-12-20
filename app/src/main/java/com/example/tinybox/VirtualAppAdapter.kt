package com.example.tinybox

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * @param scope        scope that owns icon-loading jobs (use the activity's lifecycleScope)
 * @param iconLoader   blocking icon fetch; invoked on a small, bounded IO pool
 */
class VirtualAppAdapter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val iconLoader: (packageName: String) -> android.graphics.drawable.Drawable?
) : BaseAdapter() {

    private var items: List<VirtualAppInfo> = emptyList()

    /**
     * A fling can bind dozens of rows in a moment. Plain Dispatchers.IO would run that many
     * icon loads at once (each one binder/IPC under Bcore); two at a time keeps a low-RAM,
     * low-core phone responsive and the cancelled ones for scrolled-past rows never start.
     */
    private val iconDispatcher = Dispatchers.IO.limitedParallelism(2)

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private val iconPx = dp(44)

    /** ~4 MB budget: at 44dp a bitmap is only tens of KB, so this holds a few hundred. */
    private val iconCache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** Packages whose icon lookup already returned nothing, so we don't retry on every bind. */
    private val noIcon = HashSet<String>()

    fun submitList(newItems: List<VirtualAppInfo>) {
        if (newItems == items) return // avoid a needless full relayout when nothing changed
        items = newItems
        notifyDataSetChanged()
    }

    /** Drop cached icons (e.g. after a package was reinstalled or uninstalled). */
    fun invalidateIcons() {
        iconCache.evictAll()
        noIcon.clear()
    }

    override fun getCount(): Int = items.size
    override fun getItem(position: Int): VirtualAppInfo = items[position]
    override fun getItemId(position: Int): Long = items[position].packageName.hashCode().toLong()
    override fun hasStableIds(): Boolean = true

    private class Holder(
        val icon: ImageView,
        val title: TextView,
        val subtitle: TextView
    ) {
        var iconJob: Job? = null
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val row: View
        val holder: Holder
        if (convertView == null) {
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(iconPx, iconPx).apply { marginEnd = dp(12) }
            }
            val title = TextView(context).apply { textSize = 16f }
            val subtitle = TextView(context).apply {
                textSize = 12f
                setTextColor(Color.GRAY)
            }
            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(title)
                addView(subtitle)
            }
            row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(10), dp(8), dp(10))
                addView(icon)
                addView(textCol)
            }
            holder = Holder(icon, title, subtitle)
            row.tag = holder
        } else {
            row = convertView
            holder = row.tag as Holder
        }

        val item = items[position]
        holder.title.text = item.label
        holder.subtitle.text = item.packageName
        bindIcon(holder, item.packageName)
        return row
    }

    private fun bindIcon(holder: Holder, pkg: String) {
        // A recycled row may still have a load in flight for its previous app: cancel it.
        holder.iconJob?.cancel()
        holder.iconJob = null

        val cached = iconCache.get(pkg)
        if (cached != null) {
            holder.icon.setImageBitmap(cached)
            return
        }
        holder.icon.setImageResource(android.R.drawable.sym_def_app_icon)
        if (pkg in noIcon) return

        holder.iconJob = scope.launch {
            val bmp = withContext(iconDispatcher) {
                runCatching { iconLoader(pkg)?.toBitmap(iconPx, iconPx) }.getOrNull()
            }
            if (bmp != null) {
                iconCache.put(pkg, bmp)
                holder.icon.setImageBitmap(bmp) // job is cancelled if the row was rebound
            } else {
                noIcon.add(pkg)
            }
        }
    }
}
