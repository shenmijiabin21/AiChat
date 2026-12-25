package com.aichat.app.di

import javax.inject.Qualifier

/** 应用进程级 CoroutineScope：不随页面 ViewModel 销毁，用于生成任务与后台维护。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/** 应用进程级单例（ChatGenerationManager 等）。 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppSingleton
