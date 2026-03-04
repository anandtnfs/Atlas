package com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas

import android.util.Log
import com.meta.wearable.dat.externalsampleapps.cameraaccess.openclaw.ToolResult
import com.meta.wearable.dat.externalsampleapps.cameraaccess.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

object GoogleCalendarService {
    private const val TAG = "GoogleCalendarService"
    private const val BASE_URL = "https://www.googleapis.com/calendar/v3"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchEvents(daysAhead: Int = 1): ToolResult = withContext(Dispatchers.IO) {
        val accessToken = SettingsManager.googleOAuthToken
        if (accessToken.isEmpty() || accessToken == "YOUR_GOOGLE_OAUTH_TOKEN") {
            return@withContext ToolResult.Failure("Google OAuth token not configured. Please add your token in Settings.")
        }

        val days = daysAhead.coerceIn(1, 7)
        val now = Date()
        val cal = Calendar.getInstance()
        cal.time = now
        cal.add(Calendar.DAY_OF_YEAR, days)
        val endDate = cal.time

        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        isoFormat.timeZone = TimeZone.getTimeZone("UTC")
        val timeMin = URLEncoder.encode(isoFormat.format(now), "UTF-8")
        val timeMax = URLEncoder.encode(isoFormat.format(endDate), "UTF-8")

        val url = "$BASE_URL/calendars/primary/events?" +
            "timeMin=$timeMin&timeMax=$timeMax&singleEvents=true&orderBy=startTime&maxResults=25"

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: ""

            if (response.code == 401) {
                return@withContext ToolResult.Failure("Google OAuth token expired or invalid. Please re-authenticate in Settings.")
            }

            if (!response.isSuccessful) {
                return@withContext ToolResult.Failure("Calendar API error (HTTP ${response.code})")
            }

            val json = JSONObject(body)
            val items = json.optJSONArray("items")

            if (items == null || items.length() == 0) {
                return@withContext ToolResult.Success("Your calendar is clear for the next $days day(s). No events scheduled.")
            }

            val summary = formatEvents(items, days)
            ToolResult.Success(summary)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch calendar", e)
            ToolResult.Failure("Failed to fetch calendar: ${e.message}")
        }
    }

    private fun formatEvents(items: org.json.JSONArray, daysAhead: Int): String {
        val timeFormat = SimpleDateFormat("h:mm a", Locale.US)
        val dateFormat = SimpleDateFormat("EEEE, MMM d", Locale.US)
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)

        val lines = mutableListOf<String>()
        lines.add("Calendar (${items.length()} event${if (items.length() == 1) "" else "s"} in the next $daysAhead day${if (daysAhead == 1) "" else "s"}):")

        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val title = item.optString("summary", "Untitled")
            val location = item.optString("location", "")
            val startObj = item.optJSONObject("start") ?: JSONObject()
            val endObj = item.optJSONObject("end") ?: JSONObject()

            // All-day event
            val allDayDate = startObj.optString("date", "")
            if (allDayDate.isNotEmpty()) {
                lines.add("- All day: $title")
                if (location.isNotEmpty()) lines.add("  Location: $location")
            } else {
                val startStr = startObj.optString("dateTime", "")
                val endStr = endObj.optString("dateTime", "")

                try {
                    val startDate = isoFormat.parse(startStr)
                    val endDate = isoFormat.parse(endStr)
                    if (startDate != null && endDate != null) {
                        val dayStr = dateFormat.format(startDate)
                        val startTime = timeFormat.format(startDate)
                        val endTime = timeFormat.format(endDate)
                        lines.add("- $dayStr, $startTime - $endTime: $title")
                    } else {
                        lines.add("- $title")
                    }
                } catch (e: Exception) {
                    lines.add("- $title")
                }
                if (location.isNotEmpty()) lines.add("  Location: $location")
            }

            // Attendees
            val attendees = item.optJSONArray("attendees")
            if (attendees != null && attendees.length() > 0) {
                val names = mutableListOf<String>()
                for (j in 0 until minOf(attendees.length(), 5)) {
                    val att = attendees.getJSONObject(j)
                    val name = att.optString("displayName", "").ifEmpty {
                        att.optString("email", "")
                    }
                    if (name.isNotEmpty()) names.add(name)
                }
                if (names.isNotEmpty()) {
                    lines.add("  With: ${names.joinToString(", ")}")
                }
            }
        }

        return lines.joinToString("\n")
    }
}
