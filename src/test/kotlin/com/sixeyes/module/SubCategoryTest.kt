package com.sixeyes.module

import com.sixeyes.client.extensions.Category
import com.sixeyes.client.extensions.SubCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SubCategoryTest {

    @Test
    fun `every category defines at least one subcategory whose parent matches`() {
        for (category in Category.entries) {
            val subs = category.subCategories
            assertTrue(subs.isNotEmpty(), "Category $category should have subcategories")
            assertEquals(subs.first(), category.defaultSubCategory)
            for (sub in subs) {
                assertEquals(category, sub.parent)
            }
        }
    }

    @Test
    fun `module uses default subcategory or validates matching parent`() {
        val defaultMod = Module(name = "DefaultTest", category = Category.MOVEMENT)
        assertEquals(SubCategory.BASIC, defaultMod.subCategory)

        val customMod = Module(
            name = "CustomTest",
            category = Category.COMBAT,
            subCategory = SubCategory.PROTECT
        )
        assertEquals(SubCategory.PROTECT, customMod.subCategory)

        assertFailsWith<IllegalArgumentException> {
            Module(
                name = "InvalidTest",
                category = Category.COMBAT,
                subCategory = SubCategory.RAGE
            )
        }
    }
}
