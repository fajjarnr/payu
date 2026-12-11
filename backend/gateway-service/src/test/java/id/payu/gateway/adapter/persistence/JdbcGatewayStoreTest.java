package id.payu.gateway.adapter.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Characterization of JdbcGatewayStore (gateway JDBC helper).
 *
 * <p>Plain-unit with mocked DataSource/Connection — no database. query() runs
 * its supplier on Mutiny's default worker pool; await() is deterministic
 * because the mocked work completes synchronously once scheduled. Only
 * SQLException is wrapped (IllegalStateException, exact message, same cause);
 * RuntimeExceptions from the work propagate as the same instance.
 */
class JdbcGatewayStoreTest {

    private JdbcGatewayStore store;
    private DataSource dataSource;
    private Connection connection;
 @BeforeEach
    void setUp() throws Exception {
        store = new JdbcGatewayStore();
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        store.dataSource = dataSource;
    }

    @Test
 void queryReturnsWorkResultAndClosesConnection() throws Exception {
        String value = store.query(conn -> {
            assertSame(connection, conn);
            return "done";
        }).await().indefinitely();

        assertEquals("done", value);
 verify(connection).close();
    }

    @Test
    void queryWorkSqlExceptionWrappedWithCauseAndConnectionClosed() throws Exception {
        SQLException sql = new SQLException("deadlock");

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () ->
                store.<String>query(conn -> {
                    throw sql;
                }).await().indefinitely());

        assertEquals("Gateway database operation failed", thrown.getMessage());
        assertSame(sql, thrown.getCause());
        verify(connection).close();
    }

    @Test
    void queryGetConnectionSqlExceptionWrappedSameShape() throws Exception {
        SQLException sql = new SQLException("pool exhausted");
        when(dataSource.getConnection()).thenThrow(sql);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> store.query(conn -> "never").await().indefinitely());

        assertEquals("Gateway database operation failed", thrown.getMessage());
        assertSame(sql, thrown.getCause());
    }

    @Test
    void queryRuntimeExceptionPropagatesSameInstanceUnwrapped() {
        RuntimeException boom = new RuntimeException("boom");

        RuntimeException thrown = assertThrows(RuntimeException.class, () ->
                store.<String>query(conn -> {
                    throw boom;
                }).await().indefinitely());

        assertSame(boom, thrown);
    }

    @Test
    void queryNullWorkResultAwaitsToNull() {
        Object value = store.query(conn -> null).await().indefinitely();

        assertNull(value);
    }

    @Test
    void setInstantNullAndValue() throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);
        Instant instant = Instant.parse("2026-12-11T10:15:30Z");

        JdbcGatewayStore.setInstant(statement, 2, null);
        verify(statement).setTimestamp(2, (Timestamp) null);

        JdbcGatewayStore.setInstant(statement, 3, instant);
        ArgumentCaptor<Timestamp> captor = ArgumentCaptor.forClass(Timestamp.class);
        verify(statement).setTimestamp(eq(3), captor.capture());
        assertEquals(Timestamp.from(instant), captor.getValue());
    }

    @Test
    void getInstantNullAndValue() throws Exception {
        ResultSet resultSet = mock(ResultSet.class);
        Instant instant = Instant.parse("2026-12-11T10:15:30Z");
        when(resultSet.getTimestamp("a")).thenReturn(null);
        when(resultSet.getTimestamp("b")).thenReturn(Timestamp.from(instant));

        assertNull(JdbcGatewayStore.getInstant(resultSet, "a"));
        assertEquals(instant, JdbcGatewayStore.getInstant(resultSet, "b"));
    }

    @Test
    void auditWritesExactSqlParamsActorAndClosesStatement() throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        when(connection.prepareStatement(sqlCaptor.capture())).thenReturn(statement);

        JdbcGatewayStore.audit(connection, "rate-plan", "p-1", "CREATE");

        assertEquals("INSERT INTO gateway_configuration_audit (entity_type, entity_id, action, actor) VALUES (?, ?, ?, ?)",
                sqlCaptor.getValue());
        verify(statement).setString(1, "rate-plan");
        verify(statement).setString(2, "p-1");
        verify(statement).setString(3, "CREATE");
        verify(statement).setString(4, "gateway-service");
        verify(statement).executeUpdate();
        verify(statement).close();
    }

    @Test
    void auditPrepareFailurePropagatesSqlExceptionAsIs() throws Exception {
        SQLException sql = new SQLException("no table");
        when(connection.prepareStatement(anyString())).thenThrow(sql);

        SQLException thrown = assertThrows(SQLException.class,
                () -> JdbcGatewayStore.audit(connection, "t", "i", "a"));
        assertSame(sql, thrown);
    }

    @Test
    void auditExecuteFailureStillClosesStatement() throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);
        SQLException sql = new SQLException("constraint");
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeUpdate()).thenThrow(sql);

        SQLException thrown = assertThrows(SQLException.class,
                () -> JdbcGatewayStore.audit(connection, "t", "i", "a"));
        assertSame(sql, thrown);
        verify(statement).close();
    }
}
