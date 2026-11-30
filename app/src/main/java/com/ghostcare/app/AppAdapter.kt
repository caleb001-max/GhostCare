package com.ghostcare.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(private val onCleanClick: (AppInfo) -> Unit) :
    RecyclerView.Adapter<AppAdapter.ViewHolder>() {

    private var items: List<AppInfo> = emptyList()

    fun submitList(newItems: List<AppInfo>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = items[position]
        holder.icon.setImageDrawable(app.appIcon)
        holder.name.text = app.appName
        holder.size.text =
            "${MainActivity.formatSize(app.cacheBytes)} cache · " +
                MainActivity.formatSize(app.dataBytes) + " data"
        holder.cleanButton.setOnClickListener { onCleanClick(app) }
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val icon: ImageView = itemView.findViewById(R.id.appIcon)
        val name: TextView = itemView.findViewById(R.id.appName)
        val size: TextView = itemView.findViewById(R.id.appCacheSize)
        val cleanButton: Button = itemView.findViewById(R.id.cleanButton)
    }
}
