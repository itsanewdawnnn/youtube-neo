package com.youtubeneo.youtubeapi.next.v2.mock

import co.infinum.retromock.Retromock
import com.youtubeneo.sharedutils.TestHelpers
import com.youtubeneo.googlecommon.common.converters.gson.GsonConverterFactory
import com.youtubeneo.googlecommon.common.helpers.RetrofitHelper

object MockUtils {
    fun <T> mockWithGson(clazz: Class<T>): T {
        val builder = Retromock.Builder()
        val retrofit = builder.retrofit(RetrofitHelper.buildRetrofit(GsonConverterFactory.create()))
        val defaultBodyFactory = retrofit.defaultBodyFactory { TestHelpers.openResource(it) }
        val build = defaultBodyFactory.build()

        return build.create(clazz)
    }
}