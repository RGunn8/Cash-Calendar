package com.rgunn.lunchcashflow.network

import io.ktor.client.HttpClient

expect fun createHttpClient(): HttpClient
