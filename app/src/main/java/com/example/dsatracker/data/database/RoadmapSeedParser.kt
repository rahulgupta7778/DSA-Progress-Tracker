package com.example.dsatracker.data.database

import com.example.dsatracker.data.entities.MasterProblemEntity
import com.example.dsatracker.domain.model.PlatformIdentifier
import org.json.JSONObject

data class RoadmapSeedPayload(
    val schemaVersion: Int,
    val roadmapVersion: Int,
    val sourceWorksheet: String,
    val title: String,
    val description: String,
    val problems: List<MasterProblemEntity>,
)

/**
 * Parses and validates a versioned bundled roadmap JSON document into MasterProblemEntity records.
 * Uses Android's built-in org.json to keep the offline foundation lightweight with zero extra deps.
 */
object RoadmapSeedParser {

    const val SUPPORTED_SCHEMA_VERSION = 1

    fun parse(jsonText: String): RoadmapSeedPayload {
        val root = JSONObject(jsonText)
        val schemaVersion = root.optInt("schemaVersion", 0)
        require(schemaVersion == SUPPORTED_SCHEMA_VERSION) {
            "Unsupported roadmap seed schemaVersion: $schemaVersion"
        }

        val roadmapVersion = root.optInt("roadmapVersion", 0)
        val sourceWorksheet = root.optString("sourceWorksheet", "")
        val title = root.optString("title", "DSA Master Roadmap")
        val description = root.optString("description", "")
        val problemsArray = root.optJSONArray("problems")

        val seenProblemIds = HashSet<Long>()
        val seenSerialPairs = HashSet<Pair<Int, String>>()
        var previousOrderIndex = 0

        val problems = buildList {
            if (problemsArray != null) {
                for (index in 0 until problemsArray.length()) {
                    val item = problemsArray.getJSONObject(index)
                    val problemId = item.getLong("problemId")
                    val orderIndex = if (item.has("orderIndex") && !item.isNull("orderIndex")) {
                        item.getInt("orderIndex")
                    } else {
                        index + 1
                    }
                    val serialNo = item.getInt("serialNo")
                    val subSerialNo = if (item.isNull("subSerialNo")) "" else item.optString("subSerialNo", "")
                    val phase = if (item.isNull("phase")) "" else item.optString("phase", "")
                    val topic = if (item.isNull("topic")) "" else item.optString("topic", "")
                    val subtopic = if (item.isNull("subtopic")) "" else item.optString("subtopic", "")
                    val problemName = item.getString("problemName")
                    val problemUrl = if (!item.has("problemUrl") || item.isNull("problemUrl")) {
                        null
                    } else {
                        item.getString("problemUrl").takeIf { it.isNotBlank() }
                    }
                    val platform = if (item.isNull("platform")) "" else item.optString("platform", "")
                    val difficulty = if (item.isNull("difficulty")) "" else item.optString("difficulty", "")

                    require(problemId > 0L) {
                        "Problem at index $index has non-positive problemId: $problemId"
                    }
                    require(seenProblemIds.add(problemId)) {
                        "Duplicate problemId detected in roadmap asset: $problemId"
                    }
                    require(orderIndex > previousOrderIndex) {
                        "Non-increasing orderIndex at index $index: $orderIndex (previous $previousOrderIndex)"
                    }
                    previousOrderIndex = orderIndex
                    require(serialNo > 0) {
                        "Problem at index $index has non-positive serialNo: $serialNo"
                    }
                    require(seenSerialPairs.add(serialNo to subSerialNo)) {
                        "Duplicate (serialNo, subSerialNo) detected: ($serialNo, $subSerialNo)"
                    }
                    require(problemName.isNotBlank()) {
                        "Problem at serialNo $serialNo has blank problemName"
                    }
                    require(topic.isNotBlank()) {
                        "Problem at serialNo $serialNo has blank topic"
                    }

                    val expectedPlatform = PlatformIdentifier.identifyFromUrl(problemUrl)
                    if (problemUrl != null) {
                        require(PlatformIdentifier.isValidHttpUrl(problemUrl)) {
                            "Problem at serialNo $serialNo has invalid URL: $problemUrl"
                        }
                    } else {
                        require(expectedPlatform == PlatformIdentifier.PLATFORM_UNKNOWN) {
                            "Null URL must resolve to Unknown platform"
                        }
                    }
                    require(platform == expectedPlatform) {
                        "Platform mismatch at serialNo $serialNo: expected '$expectedPlatform', found '$platform'"
                    }

                    add(
                        MasterProblemEntity(
                            problemId = problemId,
                            orderIndex = orderIndex,
                            serialNo = serialNo,
                            subSerialNo = subSerialNo,
                            phase = phase,
                            topic = topic,
                            subtopic = subtopic,
                            problemName = problemName,
                            problemUrl = problemUrl,
                            platform = platform,
                            difficulty = difficulty,
                        ),
                    )
                }
            }
        }

        return RoadmapSeedPayload(
            schemaVersion = schemaVersion,
            roadmapVersion = roadmapVersion,
            sourceWorksheet = sourceWorksheet,
            title = title,
            description = description,
            problems = problems,
        )
    }
}
