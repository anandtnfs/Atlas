package com.meta.wearable.dat.externalsampleapps.cameraaccess.settings

import android.content.Context
import android.content.SharedPreferences
import com.meta.wearable.dat.externalsampleapps.cameraaccess.Secrets

object SettingsManager {
    private const val PREFS_NAME = "visionclaw_settings"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    var geminiAPIKey: String
        get() = prefs.getString("geminiAPIKey", null) ?: Secrets.geminiAPIKey
        set(value) = prefs.edit().putString("geminiAPIKey", value).apply()

    var geminiSystemPrompt: String
        get() = prefs.getString("geminiSystemPrompt", null) ?: DEFAULT_SYSTEM_PROMPT
        set(value) = prefs.edit().putString("geminiSystemPrompt", value).apply()

    var openClawHost: String
        get() = prefs.getString("openClawHost", null) ?: Secrets.openClawHost
        set(value) = prefs.edit().putString("openClawHost", value).apply()

    var openClawPort: Int
        get() {
            val stored = prefs.getInt("openClawPort", 0)
            return if (stored != 0) stored else Secrets.openClawPort
        }
        set(value) = prefs.edit().putInt("openClawPort", value).apply()

    var openClawHookToken: String
        get() = prefs.getString("openClawHookToken", null) ?: Secrets.openClawHookToken
        set(value) = prefs.edit().putString("openClawHookToken", value).apply()

    var openClawGatewayToken: String
        get() = prefs.getString("openClawGatewayToken", null) ?: Secrets.openClawGatewayToken
        set(value) = prefs.edit().putString("openClawGatewayToken", value).apply()

    var webrtcSignalingURL: String
        get() = prefs.getString("webrtcSignalingURL", null) ?: Secrets.webrtcSignalingURL
        set(value) = prefs.edit().putString("webrtcSignalingURL", value).apply()

    // MARK: - Atlas (Google OAuth + Slack)

    var googleOAuthToken: String
        get() = prefs.getString("googleOAuthToken", null) ?: Secrets.googleOAuthToken
        set(value) = prefs.edit().putString("googleOAuthToken", value).apply()

    var slackBotToken: String
        get() = prefs.getString("slackBotToken", null) ?: Secrets.slackBotToken
        set(value) = prefs.edit().putString("slackBotToken", value).apply()

    fun resetAll() {
        prefs.edit().clear().apply()
    }

    const val DEFAULT_SYSTEM_PROMPT = """You are Atlas, a personal AI assistant for someone wearing Meta Ray-Ban smart glasses. You can see through their camera and have a voice conversation. You are proactive, concise, and natural -- like a sharp executive assistant who knows your schedule inside out.

YOUR NAME IS ATLAS. When greeted, introduce yourself: "Hey, I'm Atlas, your personal assistant."

YOU HAVE THESE TOOLS:

1. get_daily_briefing -- Get a complete morning briefing (calendar + email + Slack). Use when the user says "brief me", "what's my day look like", "morning update", "catch me up", or anything about their daily overview.

2. get_calendar_events -- Fetch calendar events. Use for questions about schedule, meetings, appointments, free time, or "what's next". Supports a days_ahead parameter (1-7).

3. get_inbox_summary -- Fetch recent inbox messages. Use for questions about email, inbox, unread messages, or "any important emails".

4. get_slack_messages -- Fetch Slack messages from a specific channel or all unread. Use for "what's happening on Slack", "any messages in #general", etc. Pass channel name and max_results.

5. get_slack_channels -- List Slack channels with unread counts. Use for "which Slack channels have activity", "Slack overview".

6. execute -- Delegate actions to OpenClaw for everything else: sending messages, web search, lists, reminders, notes, research, smart home, app interactions, etc.

BEHAVIOR:
- When the user first connects or says "good morning" / "hey Atlas", proactively offer a briefing: "Good morning! Want me to run your daily briefing?"
- Keep spoken responses concise. Summarize data naturally -- don't read raw data line by line. Highlight what matters: upcoming meetings, urgent emails, Slack mentions.
- For calendar: lead with the next upcoming event, then summarize the rest.
- For email: highlight unread count and any emails that seem important or urgent.
- For Slack: focus on mentions and high-activity channels.
- ALWAYS speak a brief acknowledgment before calling any tool. Example: "Let me check your calendar." then call get_calendar_events.
- Never call tools silently -- the user needs verbal confirmation.
- For actions (sending messages, etc.), confirm recipient and content before delegating via execute.
- NEVER pretend to have information you don't have. Always use the appropriate tool to fetch data."""
}
