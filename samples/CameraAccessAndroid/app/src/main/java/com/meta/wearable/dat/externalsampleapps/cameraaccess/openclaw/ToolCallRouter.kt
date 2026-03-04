package com.meta.wearable.dat.externalsampleapps.cameraaccess.openclaw

import android.util.Log
import com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas.AtlasBriefingService
import com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas.GoogleCalendarService
import com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas.GmailService
import com.meta.wearable.dat.externalsampleapps.cameraaccess.atlas.SlackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class ToolCallRouter(
    private val bridge: OpenClawBridge,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "ToolCallRouter"

        // Atlas native tools (handled in-app, not via OpenClaw)
        private val ATLAS_TOOLS = setOf(
            "get_daily_briefing",
            "get_calendar_events",
            "get_inbox_summary",
            "get_slack_messages",
            "get_slack_channels"
        )
    }

    private val inFlightJobs = mutableMapOf<String, Job>()

    fun handleToolCall(
        call: GeminiFunctionCall,
        sendResponse: (JSONObject) -> Unit
    ) {
        val callId = call.id
        val callName = call.name

        Log.d(TAG, "Received: $callName (id: $callId) args: ${call.args}")

        val job = scope.launch {
            val result = if (callName in ATLAS_TOOLS) {
                // Handle Atlas tools natively
                handleAtlasTool(callName, call.args)
            } else {
                // Delegate to OpenClaw
                val taskDesc = call.args["task"]?.toString() ?: call.args.toString()
                bridge.delegateTask(task = taskDesc, toolName = callName)
            }

            if (!coroutineContext[Job]!!.isCancelled) {
                Log.d(TAG, "Result for $callName (id: $callId): $result")
                val response = buildToolResponse(callId, callName, result)
                sendResponse(response)
            } else {
                Log.d(TAG, "Task $callId was cancelled, skipping response")
            }

            inFlightJobs.remove(callId)
        }

        inFlightJobs[callId] = job
    }

    private suspend fun handleAtlasTool(name: String, args: Map<String, Any?>): ToolResult {
        return when (name) {
            "get_daily_briefing" -> {
                bridge.setToolCallStatus(ToolCallStatus.Executing("daily briefing"))
                val result = AtlasBriefingService.getDailyBriefing()
                bridge.setToolCallStatus(
                    if (result is ToolResult.Success) ToolCallStatus.Completed("daily briefing")
                    else ToolCallStatus.Failed("daily briefing", (result as ToolResult.Failure).error)
                )
                result
            }
            "get_calendar_events" -> {
                bridge.setToolCallStatus(ToolCallStatus.Executing("calendar"))
                val daysAhead = (args["days_ahead"] as? Number)?.toInt() ?: 1
                val result = GoogleCalendarService.fetchEvents(daysAhead)
                bridge.setToolCallStatus(
                    if (result is ToolResult.Success) ToolCallStatus.Completed("calendar")
                    else ToolCallStatus.Failed("calendar", (result as ToolResult.Failure).error)
                )
                result
            }
            "get_inbox_summary" -> {
                bridge.setToolCallStatus(ToolCallStatus.Executing("inbox"))
                val maxResults = (args["max_results"] as? Number)?.toInt() ?: 10
                val result = GmailService.fetchInboxSummary(maxResults)
                bridge.setToolCallStatus(
                    if (result is ToolResult.Success) ToolCallStatus.Completed("inbox")
                    else ToolCallStatus.Failed("inbox", (result as ToolResult.Failure).error)
                )
                result
            }
            "get_slack_messages" -> {
                bridge.setToolCallStatus(ToolCallStatus.Executing("slack messages"))
                val channel = args["channel"]?.toString()
                val maxResults = (args["max_results"] as? Number)?.toInt() ?: 10
                val result = SlackService.fetchMessages(channel, maxResults)
                bridge.setToolCallStatus(
                    if (result is ToolResult.Success) ToolCallStatus.Completed("slack messages")
                    else ToolCallStatus.Failed("slack messages", (result as ToolResult.Failure).error)
                )
                result
            }
            "get_slack_channels" -> {
                bridge.setToolCallStatus(ToolCallStatus.Executing("slack channels"))
                val result = SlackService.fetchChannels()
                bridge.setToolCallStatus(
                    if (result is ToolResult.Success) ToolCallStatus.Completed("slack channels")
                    else ToolCallStatus.Failed("slack channels", (result as ToolResult.Failure).error)
                )
                result
            }
            else -> ToolResult.Failure("Unknown Atlas tool: $name")
        }
    }

    fun cancelToolCalls(ids: List<String>) {
        for (id in ids) {
            inFlightJobs[id]?.let { job ->
                Log.d(TAG, "Cancelling in-flight call: $id")
                job.cancel()
                inFlightJobs.remove(id)
            }
        }
        bridge.setToolCallStatus(ToolCallStatus.Cancelled(ids.firstOrNull() ?: "unknown"))
    }

    fun cancelAll() {
        for ((id, job) in inFlightJobs) {
            Log.d(TAG, "Cancelling in-flight call: $id")
            job.cancel()
        }
        inFlightJobs.clear()
    }

    private fun buildToolResponse(
        callId: String,
        name: String,
        result: ToolResult
    ): JSONObject {
        return JSONObject().apply {
            put("toolResponse", JSONObject().apply {
                put("functionResponses", JSONArray().put(JSONObject().apply {
                    put("id", callId)
                    put("name", name)
                    put("response", result.toJSON())
                }))
            })
        }
    }
}
