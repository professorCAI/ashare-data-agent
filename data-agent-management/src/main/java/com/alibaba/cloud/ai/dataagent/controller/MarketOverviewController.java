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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.alibaba.cloud.ai.dataagent.mapper.MarketOverviewMapper;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/market")
@CrossOrigin(origins = "*")
@AllArgsConstructor
public class MarketOverviewController {

	private final MarketOverviewMapper mapper;

	@GetMapping("/overview")
	public Map<String, Object> overview(@RequestParam(value = "date", required = false) String date) {
		String tradeDate = (date == null || date.isBlank()) ? mapper.latestDate() : date;
		List<Map<String, Object>> rows = mapper.dayRows(tradeDate);

		int up = 0, down = 0, flat = 0, noPrev = 0;
		List<Map<String, Object>> withPct = new ArrayList<>();
		for (Map<String, Object> r : rows) {
			Object p = r.get("prevClose");
			BigDecimal close = new BigDecimal(String.valueOf(r.get("close")));
			if (p == null) {
				noPrev++;
				continue;
			}
			BigDecimal prev = new BigDecimal(String.valueOf(p));
			BigDecimal pct = close.subtract(prev).multiply(BigDecimal.valueOf(100))
					.divide(prev, 2, RoundingMode.HALF_UP);
			if (pct.signum() > 0) {
				up++;
			}
			else if (pct.signum() < 0) {
				down++;
			}
			else {
				flat++;
			}
			Map<String, Object> m = new LinkedHashMap<>(r);
			m.put("pct", pct);
			withPct.add(m);
		}

		List<Map<String, Object>> topGainers = withPct.stream()
				.sorted(Comparator.comparing((Map<String, Object> m) -> (BigDecimal) m.get("pct")).reversed())
				.limit(5)
				.toList();
		List<Map<String, Object>> topAmount = withPct.stream()
				.sorted(Comparator.comparing((Map<String, Object> m) -> new BigDecimal(String.valueOf(m.get("amount"))))
						.reversed())
				.limit(5)
				.toList();

		Map<String, List<BigDecimal>> byIndustry = new TreeMap<>();
		for (Map<String, Object> r : withPct) {
			byIndustry.computeIfAbsent(String.valueOf(r.get("industry")), k -> new ArrayList<>())
					.add((BigDecimal) r.get("pct"));
		}
		List<Map<String, Object>> industries = byIndustry.entrySet().stream()
				.map(e -> {
					BigDecimal sum = e.getValue().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
					BigDecimal avg = sum.divide(BigDecimal.valueOf(e.getValue().size()), 2, RoundingMode.HALF_UP);
					Map<String, Object> m = new LinkedHashMap<>();
					m.put("industry", e.getKey());
					m.put("avgPct", avg);
					return m;
				})
				.sorted(Comparator.comparing((Map<String, Object> m) -> (BigDecimal) m.get("avgPct")).reversed())
				.toList();

		Map<String, Object> out = new LinkedHashMap<>();
		out.put("tradeDate", tradeDate);
		out.put("total", rows.size());
		out.put("up", up);
		out.put("down", down);
		out.put("flat", flat);
		out.put("noPrev", noPrev);
		out.put("topGainers", topGainers);
		out.put("topAmount", topAmount);
		out.put("industries", industries);
		return out;
	}

}
