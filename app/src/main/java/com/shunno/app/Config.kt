package com.shunno.app

object Config {
    // Public Supabase project values. The publishable key is safe in an app.
    // Never add a service role key or an AI provider key here.
    const val SUPABASE_URL = "https://cxtxlkxbmxpdkzbbpghu.supabase.co"
    const val SUPABASE_PUBLISHABLE_KEY = "sb_publishable_7j9V__6fcLQ7Eiul3FbZew_GZkXbXhC"

    const val REDIRECT_URI = "shunno://auth-callback"
    const val CHAT_API_URL = "https://shunno-delta.vercel.app/api/chat"

    // Send only the most recent messages as context to keep requests light.
    const val HISTORY_LIMIT = 20
}
