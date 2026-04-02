package com.meshchat.util

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.meshchat.model.ChatMessage
import java.io.File

object ChatPersistence {
    private const val FILE_NAME = "chat_history_v1.json"
    private val gson = Gson()

    fun saveMessages(context: Context, messages: List<ChatMessage>) {
        try {
            val json = gson.toJson(messages)
            context.openFileOutput(FILE_NAME, Context.MODE_PRIVATE).use {
                it.write(json.toByteArray())
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadMessages(context: Context): List<ChatMessage> {
        return try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return emptyList()
            
            val json = file.readText()
            val type = object : TypeToken<List<ChatMessage>>() {}.type
            gson.fromJson<List<ChatMessage>>(json, type) ?: emptyList()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun clearMessages(context: Context) {
        try {
            val file = File(context.filesDir, FILE_NAME)
            if (file.exists()) {
                file.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
