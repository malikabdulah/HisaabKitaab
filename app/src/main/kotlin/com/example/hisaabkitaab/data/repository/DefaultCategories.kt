package com.example.hisaabkitaab.data.repository

import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.data.local.CategoryEntity

/** Built-in categories. IDs are stable; names are only the initial, editable labels. */
object DefaultCategories {
    val all: List<CategoryEntity> = buildList {
        fun group(id: String, name: String, vararg children: Pair<String, String>) {
            add(CategoryEntity(id, name, CategoryDirection.EXPENSE, displayOrder = size))
            children.forEach { (c, n) -> add(CategoryEntity("$id.$c", n, CategoryDirection.EXPENSE, id, size)) }
        }
        group("food", "Food & Dining", "groceries" to "Groceries", "restaurant" to "Restaurant", "coffee" to "Coffee & Snacks")
        group("transport", "Transportation", "fuel" to "Fuel", "ride" to "Ride", "parking" to "Parking & Toll", "maintenance" to "Maintenance")
        group("bills", "Bills & Utilities", "phone" to "Phone & Internet", "subscriptions" to "Subscriptions")
        listOf("shopping" to "Shopping", "health" to "Healthcare", "education" to "Education", "entertainment" to "Entertainment",
            "housing" to "Housing", "travel" to "Travel", "gifts" to "Gifts", "fees" to "Fees", "other" to "Other").forEach { (i, n) -> group(i, n) }
        listOf("allowance" to "Allowance", "salary" to "Salary", "freelance" to "Freelance", "gift" to "Gift", "other" to "Other", "dividend" to "Dividends")
            .forEach { (i, n) -> add(CategoryEntity("income.$i", n, CategoryDirection.INCOME, displayOrder = size)) }
    }
}
