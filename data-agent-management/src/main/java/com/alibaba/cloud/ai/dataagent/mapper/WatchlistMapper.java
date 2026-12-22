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

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface WatchlistMapper {

	@Select("""
			SELECT w.code, s.name, s.industry, w.note, w.create_time AS createTime
			FROM watchlist w
			LEFT JOIN stock_agent.stock_info s ON s.code = w.code
			ORDER BY w.id DESC
			""")
	List<Map<String, Object>> listWithInfo();

	@Select("SELECT COUNT(*) FROM stock_agent.stock_info WHERE code = #{code}")
	int countStock(@Param("code") String code);

	@Insert("INSERT INTO watchlist (code, note) VALUES (#{code}, #{note})")
	int insert(@Param("code") String code, @Param("note") String note);

	@Delete("DELETE FROM watchlist WHERE code = #{code}")
	int deleteByCode(@Param("code") String code);

	@Select("""
			SELECT code, name, industry FROM stock_agent.stock_info
			WHERE code LIKE CONCAT('%', #{q}, '%')
			   OR name LIKE CONCAT('%', #{q}, '%')
			   OR industry LIKE CONCAT('%', #{q}, '%')
			ORDER BY code LIMIT 20
			""")
	List<Map<String, Object>> searchStocks(@Param("q") String q);

}
