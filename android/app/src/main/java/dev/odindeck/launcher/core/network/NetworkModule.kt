package dev.odindeck.launcher.core.network

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.odindeck.launcher.core.config.BrandConfig
import dev.odindeck.launcher.core.storage.EncryptedSecretStore
import dev.odindeck.launcher.core.storage.SecretStore
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class StorageBindingsModule {
    @Binds
    @Singleton
    abstract fun bindSecretStore(impl: EncryptedSecretStore): SecretStore
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideDefaultOkHttpClient(): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req =
                    chain
                        .request()
                        .newBuilder()
                        .header("User-Agent", BrandConfig.userAgent)
                        .build()
                chain.proceed(req)
            }.build()

    @Provides
    @Singleton
    @Named("lan")
    fun provideLanOkHttpClient(baseClient: OkHttpClient): OkHttpClient =
        TlsHelper
            .applyLanSelfSignedTrust(
                baseClient
                    .newBuilder()
                    .readTimeout(60, TimeUnit.SECONDS)
                    .writeTimeout(60, TimeUnit.SECONDS),
            ).build()

    fun createRetrofit(
        baseUrl: String,
        client: OkHttpClient,
        json: Json,
    ): Retrofit {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit
            .Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }
}
