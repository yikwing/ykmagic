package com.yikwing.ykquickdev.api.apiserver

import com.yikwing.ktorapi.Body
import com.yikwing.ktorapi.GET
import com.yikwing.ktorapi.KtorApi
import com.yikwing.ktorapi.POST
import com.yikwing.ktorapi.Query
import com.yikwing.ykquickdev.api.entity.HttpBinHeaders
import com.yikwing.ykquickdev.api.entity.HttpBinPostResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@KtorApi(baseUrl = "https://httpbin.org")
interface HttpBinApi {
    @GET("get")
    suspend fun getHeaders(
        @Query("token") token: String = DEFAULT_TOKEN,
    ): HttpBinHeaders

    @POST("post")
    suspend fun postData(
        @Query("token") token: String = DEFAULT_TOKEN,
        @Body body: JsonObject = DEFAULT_BODY,
    ): HttpBinPostResult

    companion object {
        const val DEFAULT_TOKEN = "abc123"
        val DEFAULT_BODY: JsonObject =
            buildJsonObject {
                put("zs", 23)
            }
    }
}
