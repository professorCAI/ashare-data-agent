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
package com.alibaba.cloud.ai.dataagent.mapper;

import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MarketOverviewMapper {

	@Select("SELECT DATE_FORMAT(MAX(trade_date), '%Y-%m-%d') FROM stock_agent.stock_daily")
	String latestDate();

	@Select("""
			WITH h AS (
			  SELECT code, trade_date, close, amount,
			         LAG(close) OVER (PARTITION BY code ORDER BY trade_date) AS prev_close
			  FROM stock_agent.stock_daily
			  WHERE trade_date <= #{date}
			)
			SELECT h.code, s.name, s.industry, h.close, h.prev_close AS prevClose, h.amount
			FROM h JOIN stock_agent.stock_info s ON s.code = h.code
			WHERE h.trade_date = #{date}
			""")
	List<Map<String, Object>> dayRows(@Param("date") String date);

}
