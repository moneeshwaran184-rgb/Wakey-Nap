package com.wakestop.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.wakestop.R

data class SearchSuggestion(
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double
)

class SearchSuggestionAdapter(
    private val onItemClick: (SearchSuggestion) -> Unit
) : RecyclerView.Adapter<SearchSuggestionAdapter.SuggestionViewHolder>() {

    private val items = mutableListOf<SearchSuggestion>()

    fun updateList(newItems: List<SearchSuggestion>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SuggestionViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_search_suggestion, parent, false)
        return SuggestionViewHolder(view)
    }

    override fun onBindViewHolder(holder: SuggestionViewHolder, position: Int) {
        val item = items[position]
        holder.bind(item)
    }

    override fun getItemCount(): Int = items.size

    inner class SuggestionViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvTitle: TextView = itemView.findViewById(R.id.tvSuggestionTitle)
        private val tvSubtitle: TextView = itemView.findViewById(R.id.tvSuggestionSubtitle)

        fun bind(item: SearchSuggestion) {
            tvTitle.text = item.title
            tvSubtitle.text = item.subtitle
            itemView.setOnClickListener {
                onItemClick(item)
            }
        }
    }
}
