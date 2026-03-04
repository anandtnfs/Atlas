package com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas

import com.meta.wearable.dat.externalsampleapps.cameraaccess.openclaw.ToolResult
import com.meta.wearable.dat.externalsampleapps.cameraaccess.settings.SettingsManager
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AtlasBriefingService {

    suspend fun getDailyBriefing(): ToolResult = coroutineScope {
        val dateFormat = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US)
        val today = dateFormat.format(Date())

        // Fetch calendar, inbox, and Slack in parallel
        val calendarDeferred = async { GoogleCalendarService.fetchEvents(daysAhead = 1) }
        val inboxDeferred = async { GmailService.fetchInboxSummary(maxResults = 10) }

        val hasSlack = SettingsManager.slackBotToken.let {
            it.isNotEmpty() && it != "YOUR_SLACK_BOT_TOKEN"
        }
        val slackDeferred = if (hasSlack) async { SlackService.fetchChannels() } else null

        val calendarResult = calendarDeferred.await()
        val inboxResult = inboxDeferred.await()
        val slackResult = slackDeferred?.await()

        val sections = mutableListOf<String>()
        sections.add("Daily Briefing for $today")
        sections.add("=" .repeat(40))

        // Calendar section
        sections.add("")
        sections.add("SCHEDULE")
        sections.add("-".repeat(20))
        when (calendarResult) {
            is ToolResult.Success -> sections.add(calendarResult.result)
            is ToolResult.Failure -> sections.add("Could not fetch calendar: ${calendarResult.error}")
        }

        // Inbox section
        sections.add("")
        sections.add("EMAIL")
        sections.add("-".repeat(20))
        when (inboxResult) {
            is ToolResult.Success -> sections.add(inboxResult.result)
            is ToolResult.Failure -> sections.add("Could not fetch inbox: ${inboxResult.error}")
        }

        // Slack section (if configured)
        if (slackResult != null) {
            sections.add("")
            sections.add("SLACK")
            sections.add("-".repeat(20))
            when (slackResult) {
                is ToolResult.Success -> sections.add(slackResult.result)
                is ToolResult.Failure -> sections.add("Could not fetch Slack: ${slackResult.error}")
            }
        }

        ToolResult.Success(sections.joinToString("\n"))
    }
}
