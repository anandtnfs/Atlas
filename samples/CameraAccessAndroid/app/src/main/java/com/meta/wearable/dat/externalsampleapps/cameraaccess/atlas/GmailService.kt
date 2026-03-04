package com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas

import android.util.Log
import com.meta.wearable.dat.externalsampleapps.cameraaccess.openclaw.ToolResult
import com.meta.wearable.dat.externalsampleapps.cameraaccess.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object GmailService {
    private const val TAG = "GmailService"
    private const val BASE_URL = "https://www.googleapis.com/gmail/v1/users/me"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchInboxSummary(maxResults: Int = 10): ToolResult = withContext(Dispatchers.IO) {
        val accessToken = SettingsManager.googleOAuthToken
        if (accessToken.isEmpty() || accessToken == "YOUR_GOOGLE_OAUTH_TOKEN") {
            return@withContext ToolResult.Failure("Google OAuth token not configured. Please add your token in Settings.")
        }

        val count = maxResults.coerceIn(1, 20)

        // Step 1: List recent message IDs
        val listUrl = "$BASE_URL/messages?maxResults=$count&labelIds=INBOX"

        val listRequest = Request.Builder()
            .url(listUrl)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            val listResponse = client.newCall(listRequest).execute()
            val listBody = listResponse.body?.string() ?: ""

            if (listResponse.code == 401) {
                return@withContext ToolResult.Failure("Google OAuth token expired or invalid. Please re-authenticate in Settings.")
            }

            if (!listResponse.isSuccessful) {
                return@withContext ToolResult.Failure("Gmail API error (HTTP ${listResponse.code})")
            }

            val listJSON = JSONObject(listBody)
            val messages = listJSON.optJSONArray("messages")

            if (messages == null || messages.length() == 0) {
                return@withContext ToolResult.Success("Your inbox is empty. No recent messages.")
            }

            // Step 2: Fetch metadata for each message in parallel
            val messageIds = (0 until messages.length()).map {
                messages.getJSONObject(it).getString("id")
            }

            val details = fetchMessageDetails(messageIds, accessToken)
            val summary = formatMessages(details)
            ToolResult.Success(summary)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch inbox", e)
            ToolResult.Failure("Failed to fetch inbox: ${e.message}")
        }
    }

    private suspend fun fetchMessageDetails(
        messageIds: List<String>,
        accessToken: String
    ): List<JSONObject> = coroutineScope {
        val deferreds = messageIds.map { messageId ->
            async(Dispatchers.IO) {
                val url = "$BASE_URL/messages/$messageId?format=metadata" +
                    "&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date"

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                try {
                    val response = client.newCall(request).execute()
                    if (response.isSuccessful) {
                        val body = response.body?.string() ?: return@async null
                        JSONObject(body)
                    } else null
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to fetch message $messageId", e)
                    null
                }
            }
        }

        val results = deferreds.awaitAll().filterNotNull()

        // Sort by internalDate descending
        results.sortedByDescending { it.optString("internalDate", "0").toLongOrNull() ?: 0L }
    }

    private fun formatMessages(messages: List<JSONObject>): String {
        val lines = mutableListOf<String>()
        val unreadCount = messages.count { msg ->
            val labels = msg.optJSONArray("labelIds")
            if (labels != null) {
                (0 until labels.length()).any { labels.getString(it) == "UNREAD" }
            } else false
        }

        lines.add("Inbox (${messages.size} recent, $unreadCount unread):")

        for (msg in messages) {
            val payload = msg.optJSONObject("payload")
            val headers = payload?.optJSONArray("headers")

            var from = "Unknown"
            var subject = "(no subject)"

            if (headers != null) {
                for (i in 0 until headers.length()) {
                    val header = headers.getJSONObject(i)
                    val name = header.optString("name", "")
                    val value = header.optString("value", "")
                    when (name) {
                        "From" -> {
                            // Extract display name from "Name <email>" format
                            val angleBracketIdx = value.indexOf('<')
                            from = if (angleBracketIdx > 0) {
                                value.substring(0, angleBracketIdx).trim().replace("\"", "")
                            } else {
                                value
                            }
                        }
                        "Subject" -> subject = value
                    }
                }
            }

            val labels = msg.optJSONArray("labelIds")
            val isUnread = if (labels != null) {
                (0 until labels.length()).any { labels.getString(it) == "UNREAD" }
            } else false
            val marker = if (isUnread) "[NEW] " else ""

            lines.add("- $marker$from: $subject")
        }

        return lines.joinToString("\n")
    }
}
