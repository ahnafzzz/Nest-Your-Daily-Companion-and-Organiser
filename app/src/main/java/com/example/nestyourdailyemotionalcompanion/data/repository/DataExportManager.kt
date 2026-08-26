package com.example.nestyourdailyemotionalcompanion.data.repository

import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationMessage
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.local.entity.SurveyResponse
import org.json.JSONArray
import org.json.JSONObject

class DataExportManager {

    private fun csvField(value: Any?): String {
        val text = value?.toString() ?: ""
        return "\"${text.replace("\"", "\"\"")}\""
    }

    fun exportToCsv(
        records: List<EmotionRecord>,
        responses: List<SurveyResponse>,
        chatLogs: List<ConversationMessage>
    ): String {
        val sb = StringBuilder()
        sb.append("Type,Timestamp,Stress,Anxiety,Mood,Hope,Confidence,Energy,Productivity,Sleep,Social,QuestionId,Response,Role,Content,SessionId\n")
        
        records.forEach {
            sb.append(listOf("EmotionRecord", it.timestamp, it.stress, it.anxiety, it.mood, it.hope, it.confidence, it.energy, it.productivity, it.sleep, it.social, "", "", "", "", it.sessionId)
                .joinToString(",", transform = ::csvField))
                .append('\n')
        }
        
        responses.forEach {
            sb.append(listOf("SurveyResponse", it.timestamp, "", "", "", "", "", "", "", "", "", it.questionId, it.response, "", "", it.sessionId)
                .joinToString(",", transform = ::csvField))
                .append('\n')
        }

        chatLogs.forEach {
            sb.append(listOf("ChatLog", it.timestamp, "", "", "", "", "", "", "", "", "", "", "", it.role, it.content, it.conversationId)
                .joinToString(",", transform = ::csvField))
                .append('\n')
        }
        
        return sb.toString()
    }

    fun exportToJson(
        records: List<EmotionRecord>,
        responses: List<SurveyResponse>,
        chatLogs: List<ConversationMessage>
    ): String {
        val root = JSONObject()
        
        val recordsArray = JSONArray()
        records.forEach {
            val obj = JSONObject().apply {
                put("timestamp", it.timestamp)
                put("stress", it.stress)
                put("anxiety", it.anxiety)
                put("mood", it.mood)
                put("hope", it.hope)
                put("confidence", it.confidence)
                put("energy", it.energy)
                put("productivity", it.productivity)
                put("sleep", it.sleep)
                put("social", it.social)
                put("sessionId", it.sessionId)
            }
            recordsArray.put(obj)
        }
        
        val responsesArray = JSONArray()
        responses.forEach {
            val obj = JSONObject().apply {
                put("timestamp", it.timestamp)
                put("questionId", it.questionId)
                put("response", it.response)
                put("sessionId", it.sessionId)
            }
            responsesArray.put(obj)
        }

        val chatLogsArray = JSONArray()
        chatLogs.forEach {
            val obj = JSONObject().apply {
                put("timestamp", it.timestamp)
                put("role", it.role)
                put("content", it.content)
                put("sessionId", it.conversationId)
            }
            chatLogsArray.put(obj)
        }
        
        root.put("emotionRecords", recordsArray)
        root.put("surveyResponses", responsesArray)
        root.put("chatLogs", chatLogsArray)
        
        return root.toString(4)
    }
}
