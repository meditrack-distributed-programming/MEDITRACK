package ec.edu.uce.meditrack.tracking;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of MS-05 Tracking and Deadlines. It follows every referral through the events that
 * MS-03 publishes on Kafka and keeps, for each one, its current stage and since when it waits. The
 * deadline check that uses this view comes with MED-386. It keeps no clinical data.
 */
@SpringBootApplication
public class TrackingApplication {

    public static void main(String[] args) {
        SpringApplication.run(TrackingApplication.class, args);
    }
}
