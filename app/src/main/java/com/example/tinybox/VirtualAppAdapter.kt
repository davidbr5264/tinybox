package com.example.tinybox

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class VirtualAppAdapter(
    private val context: Context,
    private val items: MutableList<VirtualAppInfo> = mutableListOf()
) : BaseAdapter() {

    fun submitList(newItems: List<VirtualAppInfo>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getCount(): Int = items.size
    override fun getItem(position: Int): VirtualAppInfo = items[position]
    override fun getItemId(position: Int): Long = position.toLong()

    private class Holder(val icon: ImageView, val title: TextView, val subtitle: TextView)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val row: LinearLayout
        val holder: Holder
        if (convertView == null) {
            val icon = ImageView(context).apply {
                val size = (44 * context.resources.displayMetrics.density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = 24 }
            }
            val title = TextView(context).apply {
                textSize = 16f
            }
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
                setPadding(16, 20, 16, 20)
                addView(icon)
                addView(textCol)
            }
            holder = Holder(icon, title, subtitle)
            row.tag = holder
        } else {
            row = convertView as LinearLayout
            holder = row.tag as Holder
        }

        val item = items[position]
        holder.title.text = item.label
        holder.subtitle.text = item.packageName
        if (item.icon != null) {
            holder.icon.setImageDrawable(item.icon)
        } else {
            holder.icon.setImageResource(android.R.drawable.sym_def_app_icon)
        }
        return row
    }
}
