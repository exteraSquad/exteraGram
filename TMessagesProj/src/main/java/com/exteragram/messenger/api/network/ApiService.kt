/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.api.network

import com.exteragram.messenger.api.dto.BoostySubscriberDTO
import com.exteragram.messenger.api.dto.NowPlayingDTO
import com.exteragram.messenger.api.dto.ProfileDTO
import com.exteragram.messenger.api.dto.ProfilesV2Response
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {

    @GET("v2/profiles")
    suspend fun getAllProfiles(@Header("If-None-Match") etag: String? = null): Response<ProfilesV2Response>

    @GET("v2/profiles/updates")
    suspend fun getUpdates(
        @Query("since") since: String,
        @Header("If-None-Match") etag: String? = null
    ): Response<ProfilesV2Response>

    @GET("v1/profiles/{userId}")
    suspend fun getProfile(@Path("userId") userId: Long): Response<ProfileDTO>

    @GET("v1/profiles/{userId}/now-playing")
    suspend fun getCurrentPlayingTrack(@Path("userId") userId: Long): Response<NowPlayingDTO>

    @GET("v1/boosty-subscribers")
    suspend fun getBoostySubscribers(): Response<List<BoostySubscriberDTO>>
}