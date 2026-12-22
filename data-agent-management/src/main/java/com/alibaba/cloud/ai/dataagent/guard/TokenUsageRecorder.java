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
package com.alibaba.cloud.ai.dataagent.guard;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;

/**
 * 累计 LLM 调用的 token 用量（进程内）。流式响应只有最后一个 chunk 带 usage。
 */
@Component
public class TokenUsageRecorder {

	private final LongAdder calls = new LongAdder();

	private final LongAdder promptTokens = new LongAdder();

	private final LongAdder completionTokens = new LongAdder();

	public void record(ChatResponse response) {
		if (response == null || response.getMetadata() == null) {
			return;
		}
		Usage usage = response.getMetadata().getUsage();
		if (usage == null) {
			return;
		}
		Integer p = usage.getPromptTokens();
		Integer c = usage.getCompletionTokens();
		if (p == null && c == null) {
			return;
		}
		calls.increment();
		if (p != null) {
			promptTokens.add(p);
		}
		if (c != null) {
			completionTokens.add(c);
		}
	}

	public Map<String, Object> snapshot() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("calls", calls.sum());
		m.put("promptTokens", promptTokens.sum());
		m.put("completionTokens", completionTokens.sum());
		m.put("totalTokens", promptTokens.sum() + completionTokens.sum());
		return m;
	}

}
