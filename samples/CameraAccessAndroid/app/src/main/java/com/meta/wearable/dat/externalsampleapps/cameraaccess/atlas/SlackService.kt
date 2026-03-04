package com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas

import android.util.Log
import com.meta.wearable.dat.externalsampleapps.cameraaccess.openclaw.ToolResult
import com.meta.wearable.dat.externalsampleapps.cameraaccess.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object SlackService {
    private const val TAG = "SlackService"
    private const val BASE_URL = "https://slack.com/api"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchChannels(): ToolResult = withContext(Dispatchers.IO) {
        val token = SettingsManager.slackBotToken
        if (token.isEmpty() || token == "YOUR_SLACK_BOT_TOKEN") {
            return@withContext ToolResult.Failure("Slack bot token not configured. Please add your token in Settings.")
        }

        try {
            // Get list of channels the user is a member of
            val url = "$BASE_URL/conversations.list?types=public_channel,private_channel,mpim,im&exclude_archived=true&limit=50"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: ""
            val json = JSONObject(body)

            if (!json.optBoolean("ok", false)) {
                val error = json.optString("error", "unknown error")
                return@withContext ToolResult.Failure("Slack API error: $error")
            }

            val channels = json.optJSONArray("channels")
            if (channels == null || channels.length() == 0) {
                return@withContext ToolResult.Success("No Slack channels found.")
            }

            val lines = mutableListOf<String>()
            var totalUnread = 0
            val channelInfos = mutableListOf<Triple<String, Int, Boolean>>() // name, unread, hasMention

            for (i in 0 until channels.length()) {
                val ch = channels.getJSONObject(i)
                val isMember = ch.optBoolean("is_member", false)
                if (!isMember && !ch.optBoolean("is_im", false)) continue

                val name = ch.optString("name", ch.optString("id", "unknown"))
                val unreadCount = ch.optInt("unread_count_display", 0)
                val hasMention = ch.optInt("mention_count_display", 0) > 0
                totalUnread += unreadCount

                if (unreadCount > 0 || ch.optBoolean("is_im", false)) {
                    channelInfos.add(Triple(name, unreadCount, hasMention))
                }
            }

            // Sort by unread count descending
            channelInfos.sortByDescending { it.second }

            lines.add("Slack ($totalUnread total unread across ${channelInfos.size} active channels):")

            for ((name, unread, hasMention) in channelInfos) {
                val mention = if (hasMention) " @" else ""
                lines.add("- #$name: $unread unread$mention")
            }

            if (channelInfos.isEmpty()) {
                lines.add("All caught up! No unread messages.")
            }

            ToolResult.Success(lines.joinToString("\n"))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch Slack channels", e)
            ToolResult.Failure("Failed to fetch Slack channels: ${e.message}")
        }
    }

    suspend fun fetchMessages(channel: String? = null, maxResults: Int = 10): ToolResult = withContext(Dispatchers.IO) {
        val token = SettingsManager.slackBotToken
        if (token.isEmpty() || token == "YOUR_SLACK_BOT_TOKEN") {
            return@withContext ToolResult.Failure("Slack bot token not configured. Please add your token in Settings.")
        }

        val count = maxResults.coerceIn(1, 50)

        try {
            // If no channel specified, get unread from all channels
            if (channel.isNullOrEmpty()) {
                return@withContext fetchUnreadSummary(token, count)
            }

            // Resolve channel name to ID
            val channelId = resolveChannelId(token, channel)
                ?: return@withContext ToolResult.Failure("Channel '#$channel' not found.")

            // Fetch conversation history
            val url = "$BASE_URL/conversations.history?channel=$channelId&limit=$count"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: ""
            val json = JSONObject(body)

            if (!json.optBoolean("ok", false)) {
                val error = json.optString("error", "unknown error")
                return@withContext ToolResult.Failure("Slack API error: $error")
            }

            val messages = json.optJSONArray("messages")
            if (messages == null || messages.length() == 0) {
                return@withContext ToolResult.Success("No recent messages in #$channel.")
            }

            val lines = mutableListOf<String>()
            lines.add("Messages in #$channel (${messages.length()} recent):")

            // Cache user names
            val userCache = mutableMapOf<String, String>()

            for (i in 0 until messages.length()) {
                val msg = messages.getJSONObject(i)
                val text = msg.optString("text", "")
                val userId = msg.optString("user", "")
                val ts = msg.optString("ts", "")

                val userName = if (userId.isNotEmpty()) {
                    userCache.getOrPut(userId) { resolveUserName(token, userId) }
                } else "bot"

                val timeStr = formatTimestamp(ts)
                // Truncate long messages
                val displayText = if (text.length > 200) text.take(200) + "..." else text

                lines.add("- [$timeStr] $userName: $displayText")
            }

            ToolResult.Success(lines.joinToString("\n"))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch Slack messages", e)
            ToolResult.Failure("Failed to fetch Slack messages: ${e.message}")
        }
    }

    private fun fetchUnreadSummary(token: String, maxPerChannel: Int): ToolResult {
        val url = "$BASE_URL/conversations.list?types=public_channel,private_channel,mpim,im&exclude_archived=true&limit=20"
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()

        val response = client.newCall(request).execute()
        val body = response.body?.string() ?: ""
        val json = JSONObject(body)

        if (!json.optBoolean("ok", false)) {
            return ToolResult.Failure("Slack API error: ${json.optString("error")}")
        }

        val channels = json.optJSONArray("channels") ?: return ToolResult.Success("No channels found.")

        val lines = mutableListOf<String>()
        lines.add("Slack unread summary:")
        var totalUnread = 0

        for (i in 0 until channels.length()) {
            val ch = channels.getJSONObject(i)
            val unread = ch.optInt("unread_count_display", 0)
            if (unread == 0) continue
            totalUnread += unread
            val name = ch.optString("name", ch.optString("id", "unknown"))
            val mentions = ch.optInt("mention_count_display", 0)
            val mentionStr = if (mentions > 0) " ($mentions mentions)" else ""
            lines.add("- #$name: $unread unread$mentionStr")
        }

        if (totalUnread == 0) {
            return ToolResult.Success("All caught up on Slack! No unread messages.")
        }

        lines.add(0, "Slack ($totalUnread total unread):")
        lines.removeAt(1) // Remove the duplicate header

        return ToolResult.Success(lines.joinToString("\n"))
    }

    private fun resolveChannelId(token: String, channelName: String): String? {
        val url = "$BASE_URL/conversations.list?types=public_channel,private_channel,mpim,im&exclude_archived=true&limit=200"
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()

        val response = client.newCall(request).execute()
        val body = response.body?.string() ?: return null
        val json = JSONObject(body)

        val channels = json.optJSONArray("channels") ?: return null
        val normalizedName = channelName.removePrefix("#").lowercase()

        for (i in 0 until channels.length()) {
            val ch = channels.getJSONObject(i)
            val name = ch.optString("name", "").lowercase()
            if (name == normalizedName) {
                return ch.optString("id")
            }
        }
        return null
    }

    private fun resolveUserName(token: String, userId: String): String {
        val url = "$BASE_URL/users.info?user=$userId"
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()

        return try {
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return userId
            val json = JSONObject(body)
            val user = json.optJSONObject("user")
            user?.optString("real_name", "")?.ifEmpty {
                user.optString("name", userId)
            } ?: userId
        } catch (e: Exception) {
            userId
        }
    }

    private fun formatTimestamp(ts: String): String {
        return try {
            val seconds = ts.substringBefore(".").toLong()
            val date = Date(seconds * 1000)
            val format = SimpleDateFormat("h:mm a", Locale.US)
            format.format(date)
        } catch (e: Exception) {
            ts
        }
    }
}
