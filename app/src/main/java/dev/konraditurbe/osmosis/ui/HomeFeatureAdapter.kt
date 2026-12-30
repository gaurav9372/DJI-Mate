package dev.konraditurbe.osmosis.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import dev.konraditurbe.osmosis.R

data class HomeFeatureSlide(
    val iconRes: Int,
    val title: String,
    val desc: String
)

class HomeFeatureAdapter(
    private val items: List<HomeFeatureSlide>,
    private val onTap: () -> Unit
) : RecyclerView.Adapter<HomeFeatureAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.slideIcon)
        val title: TextView = v.findViewById(R.id.slideTitle)
        val desc: TextView = v.findViewById(R.id.slideDesc)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_home_slide, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.icon.setImageResource(item.iconRes)
        holder.title.text = item.title
        holder.desc.text = item.desc
        holder.itemView.setOnClickListener { onTap() }
    }

    override fun getItemCount(): Int = items.size
}
