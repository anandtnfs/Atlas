package com.meta.wearable.dat.externalsampleapps.cameraaccess.openclaw

import org.json.JSONArray
import org.json.JSONObject

// Gemini Tool Call (parsed from server JSON)

data class GeminiFunctionCall(
    val id: String,
    val name: String,
    val args: Map<String, Any?>
)

data class GeminiToolCall(
    val functionCalls: List<GeminiFunctionCall>
) {
    companion object {
        fun fromJSON(json: JSONObject): GeminiToolCall? {
            val toolCall = json.optJSONObject("toolCall") ?: return null
            val calls = toolCall.optJSONArray("functionCalls") ?: return null
            val functionCalls = mutableListOf<GeminiFunctionCall>()
            for (i in 0 until calls.length()) {
                val call = calls.getJSONObject(i)
                val id = call.optString("id", "")
                val name = call.optString("name", "")
                if (id.isEmpty() || name.isEmpty()) continue
                val argsObj = call.optJSONObject("args")
                val args = mutableMapOf<String, Any?>()
                if (argsObj != null) {
                    for (key in argsObj.keys()) {
                        args[key] = argsObj.opt(key)
                    }
                }
                functionCalls.add(GeminiFunctionCall(id, name, args))
            }
            return if (functionCalls.isNotEmpty()) GeminiToolCall(functionCalls) else null
        }
    }
}

// Gemini Tool Call Cancellation

data class GeminiToolCallCancellation(
    val ids: List<String>
) {
    companion object {
        fun fromJSON(json: JSONObject): GeminiToolCallCancellation? {
            val cancellation = json.optJSONObject("toolCallCancellation") ?: return null
            val idsArray = cancellation.optJSONArray("ids") ?: return null
            val ids = mutableListOf<String>()
            for (i in 0 until idsArray.length()) {
                ids.add(idsArray.getString(i))
            }
            return if (ids.isNotEmpty()) GeminiToolCallCancellation(ids) else null
        }
    }
}

// Tool Result

sealed class ToolResult {
    data class Success(val result: String) : ToolResult()
    data class Failure(val error: String) : ToolResult()

    fun toJSON(): JSONObject = when (this) {
        is Success -> JSONObject().put("result", result)
        is Failure -> JSONObject().put("error", error)
    }
}

// Tool Call Status (for UI)

sealed class ToolCallStatus {
    data object Idle : ToolCallStatus()
    data class Executing(val name: String) : ToolCallStatus()
    data class Completed(val name: String) : ToolCallStatus()
    data class Failed(val name: String, val error: String) : ToolCallStatus()
    data class Cancelled(val name: String) : ToolCallStatus()

    val displayText: String
        get() = when (this) {
            is Idle -> ""
            is Executing -> "Running: $name..."
            is Completed -> "Done: $name"
            is Failed -> "Failed: $name - $error"
            is Cancelled -> "Cancelled: $name"
        }

    val isActive: Boolean
        get() = this is Executing
}

// OpenClaw Connection State

sealed class OpenClawConnectionState {
    data object NotConfigured : OpenClawConnectionState()
    data object Checking : OpenClawConnectionState()
    data object Connected : OpenClawConnectionState()
    data class Unreachable(val message: String) : OpenClawConnectionState()
}

// Tool Declarations (for Gemini setup message)

object ToolDeclarations {
    fun allDeclarationsJSON(): JSONArray {
        return JSONArray()
            .put(executeJSON())
            .put(getDailyBriefingJSON())
            .put(getCalendarEventsJSON())
            .put(getInboxSummaryJSON())
            .put(getSlackMessagesJSON())
            .put(getSlackChannelsJSON())
    }

    private fun executeJSON(): JSONObject {
        return JSONObject().apply {
            put("name", "execute")
            put("description", "Your way to take action via OpenClaw. Use for sending messages, searching the web, adding to lists, setting reminders, creating notes, research, drafts, scheduling, smart home control, app interactions, or any request that goes beyond answering a question or reading calendar/email. When in doubt, use this tool.")
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("task", JSONObject().apply {
                        put("type", "string")
                        put("description", "Clear, detailed description of what to do. Include all relevant context: names, content, platforms, quantities, etc.")
                    })
                })
                put("required", JSONArray().put("task"))
            })
            put("behavior", "BLOCKING")
        }
    }

    private fun getDailyBriefingJSON(): JSONObject {
        return JSONObject().apply {
            put("name", "get_daily_briefing")
            put("description", "Get a complete daily briefing including today's calendar events and recent inbox messages. Use this when the user asks for their daily briefing, morning summary, or wants to know what's on their schedule and inbox.")
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject())
            })
            put("behavior", "BLOCKING")
        }
    }

    private fun getCalendarEventsJSON(): JSONObject {
        return JSONObject().apply {
            put("name", "get_calendar_events")
            put("description", "Fetch calendar events. Use when the user asks about their schedule, meetings, appointments, or what's on their calendar.")
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("days_ahead", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Number of days ahead to fetch events for. Defaults to 1 (today only). Max 7.")
                    })
                })
            })
            put("behavior", "BLOCKING")
        }
    }

    private fun getInboxSummaryJSON(): JSONObject {
        return JSONObject().apply {
            put("name", "get_inbox_summary")
            put("description", "Fetch recent inbox messages. Use when the user asks about their email, inbox, or unread messages.")
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("max_results", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Maximum number of recent messages to fetch. Defaults to 10. Max 20.")
                    })
                })
            })
            put("behavior", "BLOCKING")
        }
    }

    private fun getSlackMessagesJSON(): JSONObject {
        return JSONObject().apply {
            put("name", "get_slack_messages")
            put("description", "Fetch recent messages from a Slack channel or DM. Use when the user asks about Slack messages, what's happening in a channel, or recent conversations.")
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("channel", JSONObject().apply {
                        put("type", "string")
                        put("description", "Channel name (e.g., 'general', 'engineering') or 'dms' for direct messages. If not specified, fetches from all unread channels.")
                    })
                    put("max_results", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Maximum number of messages to fetch. Defaults to 10. Max 50.")
                    })
                })
            })
            put("behavior", "BLOCKING")
        }
    }

    private fun getSlackChannelsJSON(): JSONObject {
        return JSONObject().apply {
            put("name", "get_slack_channels")
            put("description", "List Slack channels with unread message counts. Use when the user asks what's happening on Slack, which channels have activity, or for a Slack overview.")
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject())
            })
            put("behavior", "BLOCKING")
        }
    }
}
