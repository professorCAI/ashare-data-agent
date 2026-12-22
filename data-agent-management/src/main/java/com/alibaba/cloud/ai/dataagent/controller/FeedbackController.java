/*
 * Copyright 2024-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.alibaba.cloud.ai.dataagent.controller;

import java.util.List;
import java.util.Map;

import com.alibaba.cloud.ai.dataagent.mapper.FeedbackMapper;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/feedback")
@CrossOrigin(origins = "*")
@AllArgsConstructor
public class FeedbackController {

	private final FeedbackMapper feedbackMapper;

	@PostMapping
	public ResponseEntity<Map<String, Object>> add(@RequestBody Map<String, Object> body) {
		String sessionId = String.valueOf(body.getOrDefault("sessionId", ""));
		Object voteObj = body.get("vote");
		int vote = voteObj == null ? 0 : Integer.parseInt(String.valueOf(voteObj));
		if (sessionId.isBlank() || (vote != 1 && vote != -1)) {
			return ResponseEntity.badRequest().body(Map.of("message", "sessionId 必填，vote 只能是 1 或 -1"));
		}
		Long messageId = body.get("messageId") == null ? null : Long.valueOf(String.valueOf(body.get("messageId")));
		String comment = body.get("comment") == null ? null : String.valueOf(body.get("comment"));
		feedbackMapper.insert(sessionId, messageId, vote, comment);
		return ResponseEntity.ok(Map.of("ok", true));
	}

	@GetMapping("/badcases")
	public List<Map<String, Object>> badcases(@RequestParam(value = "limit", defaultValue = "50") int limit) {
		return feedbackMapper.badcases(Math.min(limit, 200));
	}

	@GetMapping("/summary")
	public List<Map<String, Object>> summary() {
		return feedbackMapper.summary();
	}

}
