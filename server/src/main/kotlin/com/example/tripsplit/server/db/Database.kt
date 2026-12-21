package com.example.tripsplit.server.db

import java.sql.Connection
import java.sql.DriverManager

/**
 * Minimal JDBC access: one connection per transaction. Plenty for a prototype; swap in a
 * connection pool (HikariCP) and PostgreSQL for production. The SQL below sticks to the
 * subset H2 and PostgreSQL share.
 */
class Database(private val url: String, private val user: String = "", private val password: String = "") {

    fun <T> transaction(block: (Connection) -> T): T =
        DriverManager.getConnection(url, user, password).use { conn ->
            conn.autoCommit = false
            try {
                block(conn).also { conn.commit() }
            } catch (t: Throwable) {
                conn.rollback()
                throw t
            }
        }

    /** Creates tables if they don't exist yet. */
    fun migrate() = transaction { conn ->
        conn.createStatement().use { st ->
            SCHEMA.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach(st::execute)
        }
    }

    private companion object {
        // `version` is a server-wide, ever-increasing change number; clients pull "everything
        // with version > my cursor". `updated_at` is the client's edit time, used for LWW.
        val SCHEMA = """
            CREATE TABLE IF NOT EXISTS sync_meta (
                id INT PRIMARY KEY,
                last_version BIGINT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS trips (
                id VARCHAR(64) PRIMARY KEY,
                name VARCHAR(200) NOT NULL,
                base_currency VARCHAR(3) NOT NULL,
                planned_currencies VARCHAR(200) NOT NULL,
                created_at BIGINT NOT NULL,
                updated_at BIGINT NOT NULL,
                is_deleted BOOLEAN NOT NULL,
                version BIGINT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS members (
                id VARCHAR(64) PRIMARY KEY,
                trip_id VARCHAR(64) NOT NULL REFERENCES trips(id),
                name VARCHAR(200) NOT NULL,
                home_currency VARCHAR(3) NOT NULL,
                updated_at BIGINT NOT NULL,
                is_deleted BOOLEAN NOT NULL,
                version BIGINT NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_members_trip_version ON members(trip_id, version);

            CREATE TABLE IF NOT EXISTS expenses (
                id VARCHAR(64) PRIMARY KEY,
                trip_id VARCHAR(64) NOT NULL REFERENCES trips(id),
                description VARCHAR(500) NOT NULL,
                amount_minor BIGINT NOT NULL,
                currency VARCHAR(3) NOT NULL,
                paid_by_member_id VARCHAR(64) NOT NULL,
                split_type VARCHAR(20) NOT NULL,
                shares_json VARCHAR(100000) NOT NULL,
                locked_rate VARCHAR(64) NOT NULL,
                locked_rate_to VARCHAR(3) NOT NULL,
                locked_rate_as_of BIGINT NOT NULL,
                occurred_at BIGINT NOT NULL,
                created_at BIGINT NOT NULL,
                updated_at BIGINT NOT NULL,
                is_deleted BOOLEAN NOT NULL,
                version BIGINT NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_expenses_trip_version ON expenses(trip_id, version);

            CREATE TABLE IF NOT EXISTS settlements (
                id VARCHAR(64) PRIMARY KEY,
                trip_id VARCHAR(64) NOT NULL REFERENCES trips(id),
                from_member_id VARCHAR(64) NOT NULL,
                to_member_id VARCHAR(64) NOT NULL,
                amount_minor BIGINT NOT NULL,
                currency VARCHAR(3) NOT NULL,
                settled_at BIGINT NOT NULL,
                updated_at BIGINT NOT NULL,
                is_deleted BOOLEAN NOT NULL,
                version BIGINT NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_settlements_trip_version ON settlements(trip_id, version);

            INSERT INTO sync_meta (id, last_version)
                SELECT 1, 0 WHERE NOT EXISTS (SELECT 1 FROM sync_meta WHERE id = 1)
        """.trimIndent()
    }
}
