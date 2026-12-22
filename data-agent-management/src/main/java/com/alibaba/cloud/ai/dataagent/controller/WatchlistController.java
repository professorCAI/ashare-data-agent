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

import com.alibaba.cloud.ai.dataagent.mapper.WatchlistMapper;
import lombok.AllArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
@AllArgsConstructor
public class WatchlistController {

	private final WatchlistMapper watchlistMapper;

	@GetMapping("/watchlist")
	public ResponseEntity<List<Map<String, Object>>> list() {
		return ResponseEntity.ok(watchlistMapper.listWithInfo());
	}

	@PostMapping("/watchlist")
	public ResponseEntity<Map<String, Object>> add(@RequestBody Map<String, String> body) {
		String code = body.get("code");
		String note = body.getOrDefault("note", "");
		if (code == null || code.isBlank()) {
			return ResponseEntity.badRequest().body(Map.of("message", "code 不能为空"));
		}
		if (watchlistMapper.countStock(code) == 0) {
			return ResponseEntity.badRequest().body(Map.of("message", "股票代码不存在：" + code));
		}
		try {
			watchlistMapper.insert(code, note);
		}
		catch (DuplicateKeyException e) {
			return ResponseEntity.badRequest().body(Map.of("message", "已在自选股中：" + code));
		}
		return ResponseEntity.ok(Map.of("code", code));
	}

	@DeleteMapping("/watchlist/{code}")
	public ResponseEntity<Map<String, Object>> remove(@PathVariable("code") String code) {
		watchlistMapper.deleteByCode(code);
		return ResponseEntity.ok(Map.of("code", code));
	}

	@GetMapping("/stocks/search")
	public ResponseEntity<List<Map<String, Object>>> search(@RequestParam("q") String q) {
		if (q == null || q.isBlank()) {
			return ResponseEntity.ok(List.of());
		}
		return ResponseEntity.ok(watchlistMapper.searchStocks(q.trim()));
	}

}
