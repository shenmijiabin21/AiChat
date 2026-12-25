package com.aichat.app.data.local

import androidx.room.RoomDatabase
import androidx.room.withTransaction

/** 事务边界抽象：生产环境走 Room 事务，单元测试可用直接执行的假实现。 */
interface TransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}

class RoomTransactionRunner(private val db: RoomDatabase) : TransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = db.withTransaction(block)
}

/** 无事务环境的测试替身：直接执行。 */
object DirectTransactionRunner : TransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = block()
}
