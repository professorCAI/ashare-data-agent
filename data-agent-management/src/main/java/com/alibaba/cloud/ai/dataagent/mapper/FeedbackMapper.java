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

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FeedbackMapper {

	@Insert("""
			INSERT INTO answer_feedback (session_id, message_id, vote, comment)
			VALUES (#{sessionId}, #{messageId}, #{vote}, #{comment})
			""")
	int insert(@Param("sessionId") String sessionId, @Param("messageId") Long messageId,
			@Param("vote") Integer vote, @Param("comment") String comment);

	@Select("""
			SELECT id, session_id AS sessionId, message_id AS messageId, vote, comment,
			       create_time AS createTime
			FROM answer_feedback WHERE vote = -1
			ORDER BY id DESC LIMIT #{limit}
			""")
	List<Map<String, Object>> badcases(@Param("limit") int limit);

	@Select("SELECT vote, COUNT(*) AS n FROM answer_feedback GROUP BY vote")
	List<Map<String, Object>> summary();

}
