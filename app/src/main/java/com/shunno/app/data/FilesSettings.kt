package com.shunno.app.data

import android.content.Context
import android.content.SharedPreferences

class FilesSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("shunno_files", Context.MODE_PRIVATE)

    fun getFolderUri(userId: String): String? = prefs.getString(key(userId), null)

    fun setFolderUri(userId: String, uri: String) {
        prefs.edit().putString(key(userId), uri).apply()
    }

    private fun key(userId: String): String = "folder_uri_$userId"
}
