package io.legado.app.data.entities

/** 书源生命周期监听使用的轻量状态，不加载书源规则正文。 */
data class BookSourceStatusLite(
    val bookSourceUrl: String,
    val enabled: Boolean,
)
