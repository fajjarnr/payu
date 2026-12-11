package id.payu.jms.health;

import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.JMSException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization of {@link JmsHealthIndicator} (loop 57): UP only after
 * createConnection + start succeed; connection always closed via
 * try-with-resources when one was created; DOWN retains provider detail.
 */
class JmsHealthIndicatorTest {

    @Test
    void upWhenConnectionStarts() throws Exception {
        Connection connection = mock(Connection.class);
        ConnectionFactory factory = mock(ConnectionFactory.class);
        when(factory.createConnection()).thenReturn(connection);
        JmsHealthIndicator indicator = new JmsHealthIndicator(factory);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("provider", "ActiveMQ Artemis");
        verify(connection).start();
        verify(connection).close();
    }

    @Test
    void downWhenCreateConnectionThrows() throws Exception {
        ConnectionFactory factory = mock(ConnectionFactory.class);
        when(factory.createConnection()).thenThrow(new JMSException("broker unreachable"));
        JmsHealthIndicator indicator = new JmsHealthIndicator(factory);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("provider", "ActiveMQ Artemis");
        assertThat(health.getDetails().get("error").toString()).contains("broker unreachable");
    }

    @Test
    void downWhenStartThrowsAndConnectionStillClosed() throws Exception {
        Connection connection = mock(Connection.class);
        ConnectionFactory factory = mock(ConnectionFactory.class);
        when(factory.createConnection()).thenReturn(connection);
        org.mockito.Mockito.doThrow(new JMSException("start failed")).when(connection).start();
        JmsHealthIndicator indicator = new JmsHealthIndicator(factory);

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("provider", "ActiveMQ Artemis");
        verify(connection).close();
    }
}
