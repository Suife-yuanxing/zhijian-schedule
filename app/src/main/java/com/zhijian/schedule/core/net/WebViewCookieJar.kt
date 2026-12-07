package com.zhijian.schedule.core.net

import android.webkit.CookieManager
import com.zhijian.schedule.core.jw.cookie.JwCookieStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * 与系统 WebView 共享 Cookie：用户在 WebView 里登录教务后，
 * OkHttp 抓取课表（HTTP 重放）自动带上会话（方案 4.10）。
 *
 * ## 加密快照是「附加」，不是「替代」
 * 系统 [CookieManager] 仍是实时共享层——它的读写语义一个字都没改。快照只在旁边记一份：
 * 进程被系统回收后，`CookieManager` 里那些没有过期时间的会话 Cookie 可能已经不在，
 * 抓取就会落到登录页。快照用来把这份会话补回来。
 *
 * 快照是否接收这次写入由 [JwCookieStore] 自己的作用域决定（只有抓取链路会开），
 * 这里不做判断，避免把「哪些域该存」的知识散成两份。
 */
class WebViewCookieJar(
    private val snapshotStore: JwCookieStore? = null,
    /** 写快照用的作用域：用 IO 调度器，绝不占用调用线程 */
    private val snapshotScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : CookieJar {
    override fun saveFromResponse(
        url: HttpUrl,
        cookies: List<Cookie>,
    ) {
        val manager = CookieManager.getInstance()
        cookies.forEach { cookie ->
            manager.setCookie(url.toString(), cookie.toString())
        }
        manager.flush()
        val store = snapshotStore ?: return
        if (cookies.isEmpty()) return
        // 快照写入在后台进行：它的失败与延迟都不该影响这次网络响应
        snapshotScope.launch {
            runCatching { store.recordResponse(url.toString(), cookies) }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val header = CookieManager.getInstance().getCookie(url.toString()) ?: return emptyList()
        return header.split(";").mapNotNull { part ->
            Cookie.parse(url, part.trim())
        }
    }
}
