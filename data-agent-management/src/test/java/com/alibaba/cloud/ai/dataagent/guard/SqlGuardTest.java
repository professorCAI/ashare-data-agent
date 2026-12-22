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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlGuardTest {

	@Test
	void allowsSimpleSelectAndAppendsLimit() {
		String out = SqlGuard.enforceReadOnly("SELECT code, close FROM stock_daily WHERE code='600000'");
		assertTrue(out.startsWith("SELECT code, close FROM stock_daily"));
		assertTrue(out.endsWith("LIMIT 1000"));
	}

	@Test
	void keepsExistingLimit() {
		assertEquals("SELECT code FROM stock_info LIMIT 5",
				SqlGuard.enforceReadOnly("SELECT code FROM stock_info LIMIT 5;"));
	}

	@Test
	void allowsWithSelect() {
		assertTrue(SqlGuard.enforceReadOnly("WITH t AS (SELECT code FROM stock_info) SELECT * FROM t")
			.endsWith("LIMIT 1000"));
	}

	@Test
	void rejectsUpdate() {
		assertThrows(IllegalArgumentException.class,
				() -> SqlGuard.enforceReadOnly("UPDATE stock_daily SET close = 0 WHERE code='600000'"));
	}

	@Test
	void rejectsDelete() {
		assertThrows(IllegalArgumentException.class, () -> SqlGuard.enforceReadOnly("DELETE FROM stock_info"));
	}

	@Test
	void rejectsDrop() {
		assertThrows(IllegalArgumentException.class, () -> SqlGuard.enforceReadOnly("DROP TABLE stock_daily"));
	}

	@Test
	void rejectsMultipleStatements() {
		assertThrows(IllegalArgumentException.class,
				() -> SqlGuard.enforceReadOnly("SELECT 1; DROP TABLE stock_info"));
	}

}
