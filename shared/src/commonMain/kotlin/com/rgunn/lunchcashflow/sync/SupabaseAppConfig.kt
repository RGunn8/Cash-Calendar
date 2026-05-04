package com.rgunn.lunchcashflow.sync

/**
 * Default (production) Supabase configuration.
 *
 * These values are public client configuration (NOT secrets).
 * Users should not need to paste these in.
 */
object SupabaseAppConfig {
    const val DEFAULT_URL: String = "https://rswylkpopemocowsgmuk.supabase.co"

    // NOTE: anon key is safe to embed in client apps; protect your data with RLS.
    const val DEFAULT_ANON_KEY: String =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InJzd3lsa3BvcGVtb2Nvd3NnbXVrIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NzU5NTUzMDYsImV4cCI6MjA5MTUzMTMwNn0.Wl2bb4wzAtbxVyLAbIt0sKObrKH4NDLHiEWMEm20zok"
}
