package com.pottyfi.shared.subsonic

import retrofit2.http.GET
import retrofit2.http.Url

/**
 * The whole Subsonic surface is GET-with-query-params, and some calls repeat a key
 * (songId[]), which @QueryMap cannot express. So URLs are built with OkHttp's
 * HttpUrl.Builder in [SubsonicClient] and handed over whole.
 */
interface SubsonicService {
    @GET
    suspend fun get(@Url url: String): SubsonicEnvelope
}
