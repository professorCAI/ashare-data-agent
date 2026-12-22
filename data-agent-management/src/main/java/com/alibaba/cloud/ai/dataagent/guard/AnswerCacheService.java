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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 问答结果缓存：key = agentId + 规范化后的问题；TTL 默认 300s。
 */
@Service
public class AnswerCacheService {

	private final StringRedisTemplate redis;

	private final Duration ttl;

	public AnswerCacheService(StringRedisTemplate redis,
			@Value("${data-agent.guard.cache-ttl-seconds:300}") long ttlSeconds) {
		this.redis = redis;
		this.ttl = Duration.ofSeconds(ttlSeconds);
	}

	public String key(String agentId, String query) {
		String norm = query == null ? "" : query.trim().replaceAll("\\s+", " ");
		return "qa:cache:" + sha256(agentId + "|" + norm);
	}

	public String get(String key) {
		return redis.opsForValue().get(key);
	}

	public void put(String key, String answer) {
		if (answer != null && !answer.isBlank()) {
			redis.opsForValue().set(key, answer, ttl);
		}
	}

	private static String sha256(String s) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

}
