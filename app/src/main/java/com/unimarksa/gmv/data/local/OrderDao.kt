package com.unimarksa.gmv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface OrderDao {

    @Insert
    suspend fun insertOrder(order: OrderEntity): Long

    @Insert
    suspend fun insertItems(items: List<OrderItemEntity>)

    @Query("SELECT * FROM orders ORDER BY fechaCreacion DESC")
    suspend fun getAllOrders(): List<OrderEntity>

    /** Pedidos creados en el teléfono dentro de [desde, hasta) (millis). */
    @Query("SELECT * FROM orders WHERE fechaCreacion >= :desde AND fechaCreacion < :hasta")
    suspend fun getOrdersEntre(desde: Long, hasta: Long): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun getOrderById(id: Long): OrderEntity?

    @Query("SELECT * FROM order_items WHERE orderId = :orderId")
    suspend fun getItemsByOrderId(orderId: Long): List<OrderItemEntity>

    @Query("DELETE FROM orders WHERE id = :id")
    suspend fun deleteOrderById(id: Long)

    @Query("DELETE FROM orders")
    suspend fun deleteAllOrders()

    @Query("UPDATE orders SET estado = :estado WHERE id = :id")
    suspend fun updateEstado(id: Long, estado: String)
}