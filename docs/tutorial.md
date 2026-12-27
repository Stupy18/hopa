# Finding real potholes in a noisy Kafka stream

Many systems read a stream of reports that are partly wrong: sensors, user reports, alerts. This tutorial
shows how to turn such a stream into facts you can trust, and how to do it safely when Kafka delivers a
message twice. The example is Hopa, a live pothole map of Cluj-Napoca. All code is in this repository.

## 1. The problem

Phones in cars report every jolt they feel. The gateway puts the reports into Kafka, and the detection
service decides what is a pothole. Two things make this hard:

1. **Reports can be wrong.** A slammed door or a dropped phone looks just like a pothole.
2. **Messages can arrive twice.** After a crash or a rebalance, Kafka sends again what was not
   acknowledged (*at-least-once* delivery). If we count reports, a repeated message makes the count wrong.

```mermaid
flowchart LR
  P[Cars] -- REST --> G[Gateway] --> K1[[Kafka: drives.raw]] --> D[Detection service]
  D <--> DB[(PostGIS: spots)]
  D --> K2[[Kafka: potholes.detected]] --> M[Live map]
```

## 2. Why counting reports is not enough

The first version of the detector had a simple rule: *three different cars felt something here, so it is
a pothole*. It found the real potholes, but the map slowly filled with fake ones. Each false alarm is
rare, but the detector never forgot one. Sooner or later, three of them fell on the same place.

Asking for five cars instead of three only delays this. The real mistake is that the rule looks only at
cars that felt something. It never asks how many cars drove there and felt **nothing**.

## 3. Report the silence too

So the message must change. A car no longer sends single jolts but short pieces of road, a few hundred
meters long, together with everything it felt there. Most have no bumps at all, and that is
useful information (`DriveEvent.java`):

```java
public record DriveEvent(
        UUID id,
        String reporter,
        List<Point> points,
        List<Bump> bumps,
        Instant drivenAt) {
```

Path and bumps are in **one** message on purpose. With two topics, we would have to wait for the matching
message and handle the case that it never comes.

## 4. Compare hits with passes

A place where a car felt something is a *spot*. For each drive, the detector looks up the spots near
its path with PostGIS. For every spot, the drive is either a **hit** (a bump within 15 m) or a **miss**
(the path passes within 10 m, but without a bump). The rules are in `Spot.java`:

| Change | Rule |
| --- | --- |
| Candidate becomes a pothole | 3 different cars felt it, and they are at least 20% of all passes |
| Candidate is deleted | 20 cars passed and the first rule is still not true |
| Pothole becomes repaired | Too many misses in a row to be bad luck |

The heart of the first rule, in the method `hit`:

```java
boolean confirmed = status != Status.ACTIVE
        && names.size() >= MIN_REPORTERS
        && newHits >= MIN_HIT_RATE * newPasses;
```

**Why 20%?** In the simulator, 80% of the cars feel a real pothole. Cars on a crossing street pass
close to it without touching it, so the measured rate can be much lower. False alarms are around
0.1% per pass. Any limit between the two works, and 20% leaves room on both sides.

**When is it repaired?** Usually 80% of the cars feel a pothole, so one miss happens in 20% of the
passes. Eight misses in a row happen by luck about 3 times in a million (0.2⁸). If only 25% of the cars feel
it, eight misses are normal and we must wait for about 40. So the detector calculates the number from the
usual rate of each pothole:

```java
double misses = Math.ceil(Math.log(REPAIR_DOUBT) / Math.log(1 - Math.min(usualRate, 0.99)));
```

Everything is counted in cars, not in days. The same rules therefore work on a boulevard and on a quiet
street; the quiet one only takes longer.

## 5. Count every message exactly once

Kafka cannot promise that a message arrives only once, but the database can make sure it is *counted* only
once. Each drive has an id, and the id is stored **in the same transaction** as the new counts
(`PotholeDetector.handle`, shortened):

```java
@Transactional
public List<PotholeEvent> handle(DriveEvent drive) {
    spots.lock(cells);                                 // see below
    List<Spot> nearby = spots.findNear(drive);
    if (!spots.markHandled(drive.id())) {              // INSERT ... ON CONFLICT DO NOTHING
        return nearby.stream().filter(s -> s.status() != Spot.Status.CANDIDATE)
                .map(PotholeDetector::toEvent).toList();
    }
    DriveMatcher.Result result = DriveMatcher.match(drive, nearby);
    result.changed().forEach(spots::save);
    result.deleted().forEach(spots::delete);
    return result.news().stream().map(PotholeDetector::toEvent).toList();
}
```

Three details matter:

- **A repeated drive still returns the potholes nearby.** The service may crash *after* the database
  commit but *before* it has sent the result to Kafka. The drive then comes again. We must not count it
  twice, but we must repeat the news, or the map would never hear about it.
- **Repeated news does no harm.** Every event contains the full state of the pothole and a `version` that
  grows with each change. The road map service ignores an event that is older than what it has.
- **Two drives at the same time must not create the same spot twice.** The listener runs three threads. Before
  it searches, a thread locks the small map cells around each bump (`pg_advisory_xact_lock`), always
  in sorted order so that two threads cannot block each other forever.

## 6. The result

Both rules ran on the same simulated traffic: 2000 cars for 10 minutes at 15x speed, on a made-up street
grid of 573 km with 60 hidden potholes and random false alarms.

| | Real potholes found | Fake potholes on the map |
| --- | --- | --- |
| Three cars felt something | 60 of 60 | 85 |
| **Hits compared with passes** | **60 of 60** | **0** |

This comes at a price: cars must send where they drove, not only where they felt something. That means
more messages and more personal data. Hopa sends short pieces, and the gateway replaces the user name with
a code that changes every day (`Pseudonyms.java`).

**What it does not solve:** a speed bump or a tram track is felt by almost every car, so the detector
would call it a pothole. These places need a list of exceptions, for example from OpenStreetMap. The
numbers also come from a simulation; the limits must be checked with real phones.

## 7. Try it yourself

You need Docker Desktop.

```
git clone https://github.com/Stupy18/hopa.git
cd hopa
docker compose up -d --build
```

1. Open http://localhost:8080 and log in with `admin` / `admin`.
2. In **Simulator**, choose 2000 cars and press **Start**. Watch **Hidden potholes found** grow while
   **On the map, but not real** stays at or near 0.
3. Press **Stop**, choose 300 cars and 5x speed, and press **Start**. Click a pothole and then **Repair this
   road**. After some seconds it becomes a green ring. Nobody told the detector.
4. Look at the stream itself:

```
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic drives.raw
```

The rules are plain Java without database or Kafka, so they are easy to test: see `SpotTest.java`.

## What to remember

- In a noisy stream, silence is data. Count the cases where nothing happened too.
- At-least-once delivery is fine if you store the message id together with the result.
- Send the full state with a version, and repeated or late messages do no harm.
