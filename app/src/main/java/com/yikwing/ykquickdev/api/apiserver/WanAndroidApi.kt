package com.yikwing.ykquickdev.api.apiserver

import com.yikwing.ktorapi.GET
import com.yikwing.ktorapi.KtorApi
import com.yikwing.network.BaseHttpResult
import com.yikwing.ykquickdev.api.entity.ChapterBean

@KtorApi
interface WanAndroidApi {
    @GET("wxarticle/chapters/json")
    suspend fun getChapters(): BaseHttpResult<List<ChapterBean>>
}
