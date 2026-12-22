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

import com.alibaba.druid.DbType;
import com.alibaba.druid.sql.SQLUtils;
import com.alibaba.druid.sql.ast.SQLStatement;
import com.alibaba.druid.sql.ast.statement.SQLSelectQueryBlock;
import com.alibaba.druid.sql.ast.statement.SQLSelectStatement;

import java.util.List;

/**
 * SQL 只读守卫：只放行单条 SELECT / WITH 查询；没有 LIMIT 时兜底加 LIMIT 1000。
 */
public final class SqlGuard {

	public static final int MAX_ROWS = 1000;

	private SqlGuard() {
	}

	public static String enforceReadOnly(String sql) {
		if (sql == null || sql.isBlank()) {
			throw new IllegalArgumentException("SQL 为空");
		}
		String s = sql.trim();
		while (s.endsWith(";")) {
			s = s.substring(0, s.length() - 1).trim();
		}
		List<SQLStatement> stmts;
		try {
			stmts = SQLUtils.parseStatements(s, DbType.mysql);
		}
		catch (RuntimeException ex) {
			throw new IllegalArgumentException("SQL 无法解析：" + ex.getMessage(), ex);
		}
		if (stmts.size() != 1) {
			throw new IllegalArgumentException("只允许一条 SQL 语句，实际 " + stmts.size() + " 条");
		}
		if (!(stmts.get(0) instanceof SQLSelectStatement select)) {
			throw new IllegalArgumentException("只允许 SELECT 查询，拒绝 " + stmts.get(0).getClass().getSimpleName());
		}
		if (!hasLimit(select)) {
			s = s + " LIMIT " + MAX_ROWS;
		}
		return s;
	}

	private static boolean hasLimit(SQLSelectStatement select) {
		SQLSelectQueryBlock block = select.getSelect().getQueryBlock();
		return block != null && block.getLimit() != null;
	}

}
