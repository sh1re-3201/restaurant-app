package com.kuliah.app.data

import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface RestoranApi {

    @GET("api/menu")
    suspend fun getMenu(): Response<DataResponse<List<MenuItemDto>>>

    @GET("api/pesanan")
    suspend fun getOrders(
        @Query("sebelum") sebelum: String? = null
    ): Response<OrderListResponseDto>

    @GET("api/pesanan/{id}")
    suspend fun getOrderDetail(
        @Path("id") id: String
    ): Response<DataResponse<OrderDetailDto>>

    @POST("api/pesanan")
    suspend fun createOrder(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: CreateOrderRequest
    ): Response<DataResponse<OrderDetailDto>>

    @PATCH("api/pesanan/{id}")
    suspend fun updateOrderStatus(
        @Path("id") id: String,
        @Body body: UpdateStatusRequest
    ): Response<DataResponse<OrderDetailDto>>

    companion object {
        fun create(session: AuthSession): RestoranApi {
            val basicHeader = Credentials.basic(
                session.username,
                session.password,
                StandardCharsets.UTF_8
            )
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("Authorization", basicHeader)
                        .header("Accept", "application/json")
                        .build()
                    chain.proceed(request)
                }
                .build()

            return Retrofit.Builder()
                .baseUrl(session.baseUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(RestoranApi::class.java)
        }
    }
}
