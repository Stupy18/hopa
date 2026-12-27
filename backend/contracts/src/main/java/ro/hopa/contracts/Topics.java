package ro.hopa.contracts;

/** Names shared by all services. */
public final class Topics {
    /** Kafka: every piece of road a phone (or the simulator) reports, with its bumps. Key = map cell. */
    public static final String DRIVES = "drives.raw";
    /** Kafka: full state of a pothole each time it changes. Key = pothole id. */
    public static final String POTHOLES = "potholes.detected";

    /** Redis pub/sub: messages every gateway replica forwards to its browsers. */
    public static final String LIVE_CHANNEL = "hopa:live";

    private Topics() {
    }
}
