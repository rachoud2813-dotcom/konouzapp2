package com.kkonouz.store

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.kkonouz.store.databinding.ItemCategoryBinding

/** One card of the categories grid. [drill] = tapping it shows its sub-categories instead of opening the books. */
data class CategoryItem(val category: Category, val label: String, val iconUri: String?, val drill: Boolean)

class CategoryAdapter(private val onClick: (CategoryItem) -> Unit) : RecyclerView.Adapter<CategoryAdapter.VH>() {

    private val items = mutableListOf<CategoryItem>()

    class VH(val b: ItemCategoryBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.b.tvName.text = item.label

        if (item.iconUri != null) {
            holder.b.ivIcon.load(item.iconUri) {
                error(R.drawable.ic_category_default)
            }
        } else {
            holder.b.ivIcon.setImageResource(R.drawable.ic_category_default)
        }

        holder.b.root.setOnClickListener { onClick(item) }
    }

    fun submit(list: List<CategoryItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }
}
