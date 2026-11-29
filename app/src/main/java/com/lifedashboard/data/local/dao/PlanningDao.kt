package com.lifedashboard.data.local.dao

import androidx.room.*
import com.lifedashboard.data.local.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanningDao {
    // Alimentos propios
    @Query("SELECT * FROM custom_foods ORDER BY name COLLATE NOCASE")
    fun observeCustomFoods(): Flow<List<CustomFoodEntity>>
    @Upsert suspend fun upsertCustomFood(food: CustomFoodEntity): Long
    @Query("DELETE FROM custom_foods WHERE id = :id") suspend fun deleteCustomFood(id: Long)
    @Query("SELECT * FROM custom_foods WHERE barcode = :barcode LIMIT 1") suspend fun customFoodByBarcode(barcode: String): CustomFoodEntity?

    // Recetas
    @Query("SELECT * FROM recipes ORDER BY name COLLATE NOCASE")
    fun observeRecipes(): Flow<List<RecipeEntity>>
    @Upsert suspend fun upsertRecipe(recipe: RecipeEntity): Long
    @Query("SELECT * FROM recipes WHERE id = :id") suspend fun recipe(id: Long): RecipeEntity?
    @Query("DELETE FROM recipes WHERE id = :id") suspend fun deleteRecipe(id: Long)

    // Plan
    @Query("SELECT * FROM plan_items WHERE dateMillis BETWEEN :start AND :end ORDER BY dateMillis, createdAt")
    fun observePlan(start: Long, end: Long): Flow<List<PlanItemEntity>>
    @Query("SELECT * FROM plan_items WHERE dateMillis BETWEEN :start AND :end")
    suspend fun planBetween(start: Long, end: Long): List<PlanItemEntity>
    @Insert suspend fun insertPlanItems(items: List<PlanItemEntity>): List<Long>
    @Query("DELETE FROM plan_items WHERE id = :id") suspend fun deletePlanItem(id: Long)
    @Query("DELETE FROM plan_items WHERE id IN (:ids)") suspend fun deletePlanItems(ids: List<Long>)

    // Lista de la compra
    @Query("SELECT * FROM shopping_items ORDER BY checked, manual DESC, name COLLATE NOCASE")
    fun observeShopping(): Flow<List<ShoppingItemEntity>>
    @Query("SELECT * FROM shopping_items") suspend fun shoppingItems(): List<ShoppingItemEntity>
    @Insert suspend fun insertShopping(items: List<ShoppingItemEntity>)
    @Query("UPDATE shopping_items SET checked = :checked WHERE id = :id") suspend fun setChecked(id: Long, checked: Boolean)
    @Query("DELETE FROM shopping_items WHERE id = :id") suspend fun deleteShopping(id: Long)
    @Query("DELETE FROM shopping_items WHERE manual = 0") suspend fun deleteGeneratedShopping()
    @Query("DELETE FROM shopping_items WHERE checked = 1") suspend fun deleteCheckedShopping()

    // Productos escaneados
    @Query("SELECT * FROM product_cache WHERE barcode = :barcode") suspend fun cachedProduct(barcode: String): CachedProductEntity?
    @Upsert suspend fun cacheProduct(p: CachedProductEntity)
}
