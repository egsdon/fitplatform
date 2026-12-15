package io.fitplatform.backend

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.simple.JdbcClient
import kotlin.test.assertEquals

/**
 * Every foreign key has an index that starts with its columns. Postgres doesn't make one: without it, deleting a
 * parent row (an account, a draft plan, an activity) reads the whole child table, every user's rows, to find the
 * children to delete or unlink. A partial index doesn't count unless all it leaves out is rows whose key is empty,
 * since the cascade has to reach the rows it leaves out (soft-deleted ones, say) too.
 */
class SchemaIndexTest : IntegrationTest() {

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Test
    fun `every foreign key has an index that starts with its columns`() {
        val unindexed = jdbc.sql(
            """
            select c.conrelid::regclass::text || ' (' || string_agg(a.attname, ', ' order by k.i) || ')'
            from pg_constraint c
            cross join lateral unnest(c.conkey) with ordinality as k(attnum, i)
            join pg_attribute a on a.attrelid = c.conrelid and a.attnum = k.attnum
            where c.contype = 'f' and c.connamespace = current_schema()::regnamespace
              and not exists (
                select 1 from pg_index x
                where x.indrelid = c.conrelid
                  and (string_to_array(x.indkey::text, ' ')::int2[])[1:cardinality(c.conkey)] @> c.conkey
                  and (string_to_array(x.indkey::text, ' ')::int2[])[1:cardinality(c.conkey)] <@ c.conkey
                  and (
                    x.indpred is null
                    or (cardinality(c.conkey) = 1 and pg_get_expr(x.indpred, x.indrelid) = (
                      select '(' || quote_ident(n.attname) || ' IS NOT NULL)' from pg_attribute n
                      where n.attrelid = c.conrelid and n.attnum = c.conkey[1]
                    ))
                  )
              )
            group by c.oid, c.conrelid
            order by 1
            """.trimIndent(),
        ).query(String::class.java).list()

        assertEquals(emptyList(), unindexed, "Foreign keys with no index to follow them")
    }
}
