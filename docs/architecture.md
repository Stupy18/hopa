# Hopa architecture

The first three diagrams follow the [C4 model](https://c4model.com) and zoom in step by step: the system
in its world, the containers inside it, and the components inside one container. The UML diagrams then
show how things happen over time.

1. [C4 level 1: system context](#1-c4-level-1-system-context)
2. [C4 level 2: containers](#2-c4-level-2-containers)
3. [C4 level 3: components of the detection service](#3-c4-level-3-components-of-the-detection-service)
4. [UML sequence: from a drive to a pothole on the map](#4-uml-sequence-from-a-drive-to-a-pothole-on-the-map)
5. [UML sequence: a PDF report, also when it fails](#5-uml-sequence-a-pdf-report-also-when-it-fails)
6. [UML state machine: the life of a pothole](#6-uml-state-machine-the-life-of-a-pothole)
7. [UML class diagram: the detector](#7-uml-class-diagram-the-detector)

## 1. C4 level 1: system context

```mermaid
flowchart TB
  driver["<b>Driver</b><br/>[Person]<br/>Reports where the car drove<br/>and what it felt"]:::person
  visitor["<b>Visitor</b><br/>[Person]<br/>Looks at the live map"]:::person
  admin["<b>Admin</b><br/>[Person]<br/>Runs the simulator,<br/>asks for reports"]:::person
  guest["<b>Guest</b><br/>[Person]<br/>Shakes a phone<br/>to hit a pothole"]:::person
  hopa["<b>Hopa</b><br/>[Software system]<br/>Finds potholes from the movement of cars,<br/>shows them live and notices repairs"]:::system
  osm["<b>OpenStreetMap, Overpass API</b><br/>[External system]<br/>Streets of Cluj"]:::external
  tiles["<b>OpenFreeMap</b><br/>[External system]<br/>Background map"]:::external

  driver -->|"sends drives<br/>[REST]"| hopa
  visitor -->|"watches<br/>[web browser]"| hopa
  admin -->|"controls<br/>[web browser]"| hopa
  guest -->|"shakes<br/>[phone browser]"| hopa
  hopa -->|"downloads streets once<br/>[HTTPS]"| osm
  hopa -->|"browser loads map tiles<br/>[HTTPS]"| tiles

  classDef person fill:#08427b,stroke:#052e56,color:#fff
  classDef system fill:#1168bd,stroke:#0b4884,color:#fff
  classDef external fill:#6b6b6b,stroke:#4d4d4d,color:#fff
```

The simulator plays the drivers and uses the same public API. Guests ride along in one of its cars.

## 2. C4 level 2: containers

```mermaid
flowchart TB
  user["<b>Visitor, driver, admin</b><br/>[Person]"]:::person

  subgraph hopa["Hopa [Software system]"]
    web["<b>Web server and shell</b><br/>[Container: nginx, Angular]<br/>Page, load balancer,<br/>only public door"]:::container
    map["<b>Map micro frontend</b><br/>[Container: Angular, MapLibre]"]:::container
    dash["<b>Dashboard micro frontend</b><br/>[Container: Angular]<br/>Login, reports, simulator"]:::container
    phone["<b>Phone micro frontend</b><br/>[Container: Angular]<br/>Guests shake their phone"]:::container
    gw["<b>API gateway, 2 replicas</b><br/>[Container: Spring Boot]<br/>Public REST API, JWT,<br/>WebSocket"]:::container
    sim["<b>Simulator</b><br/>[Container: Spring Boot]<br/>Cars on the streets of Cluj"]:::container
    kafka[["<b>Kafka</b><br/>[Container: event stream]<br/>drives.raw, potholes.detected"]]:::infra
    rabbit[["<b>RabbitMQ</b><br/>[Container: message broker]<br/>report.jobs, report.failed"]]:::infra
    redis[["<b>Redis</b><br/>[Container: pub/sub]<br/>hopa:live"]]:::infra
    det["<b>Detection service</b><br/>[Container: Spring Boot]<br/>Decides what is a pothole"]:::container
    road["<b>Road map service</b><br/>[Container: Spring Boot]<br/>Answers map queries"]:::container
    rep["<b>Report service</b><br/>[Container: Spring Boot]<br/>Works on report jobs"]:::container
    fn["<b>PDF function</b><br/>[Container: AWS Lambda, Node.js]<br/>Draws one report"]:::container
    ddb[("<b>detection</b><br/>[Database: PostGIS]")]:::db
    rdb[("<b>roadmap</b><br/>[Database: PostGIS]")]:::db
    pdb[("<b>report</b><br/>[Database: PostgreSQL]")]:::db
  end

  user -->|"HTTP, WebSocket"| web
  web -->|"/mfe/map"| map
  web -->|"/mfe/dashboard"| dash
  web -->|"/mfe/phone"| phone
  web -->|"/api, /ws"| gw
  sim -->|"drives [REST]"| web
  gw -->|"drives"| kafka
  gw -->|"report jobs"| rabbit
  gw -->|"queries [REST]"| road
  gw -->|"status, PDF [REST]"| rep
  gw -->|"control, phones [REST]"| sim
  kafka -->|"drives"| det
  det -->|"potholes"| kafka
  kafka -->|"potholes"| road
  det --> ddb
  road --> rdb
  rabbit -->|"jobs"| rep
  rep -->|"potholes [REST]"| road
  rep -->|"streets [REST]"| sim
  rep -->|"invoke [HTTP]"| fn
  rep --> pdb
  road -->|"changed pothole"| redis
  rep -->|"report is ready"| redis
  sim -->|"car positions"| redis
  redis -->|"live messages"| gw

  classDef person fill:#08427b,stroke:#052e56,color:#fff
  classDef container fill:#1f6fb8,stroke:#155084,color:#fff
  classDef infra fill:#7a4b00,stroke:#523200,color:#fff
  classDef db fill:#2f6b45,stroke:#1f482e,color:#fff
```

Left out to keep it readable: the gateway also calls the detection service when an admin clears the map,
and the browser loads background tiles from OpenFreeMap.

**Why three kinds of messaging?**

| | Used for | Why |
| --- | --- | --- |
| Kafka | Drives and potholes | A continuous stream that several services read, each at its own speed |
| RabbitMQ | Report jobs | Exactly one worker does each job, with retries and a queue for failed jobs |
| Redis pub/sub | Live messages to browsers | Every gateway replica gets every message; nothing has to be stored |

## 3. C4 level 3: components of the detection service

```mermaid
flowchart LR
  kin[["<b>Kafka</b><br/>drives.raw"]]:::infra
  kout[["<b>Kafka</b><br/>potholes.detected"]]:::infra
  gw["<b>API gateway</b><br/>[Container]"]:::container

  subgraph det["Detection service [Container: Spring Boot]"]
    listener["<b>DriveListener</b><br/>[Component: Kafka listener]<br/>Reads drives, sends news"]:::component
    detector["<b>PotholeDetector</b><br/>[Component: Spring service]<br/>One transaction per drive,<br/>ignores repeated drives"]:::component
    matcher["<b>DriveMatcher, Spot</b><br/>[Component: plain Java]<br/>The rules, without database"]:::component
    repo["<b>SpotRepository</b><br/>[Component: JDBC]<br/>Search by distance, locks"]:::component
    internal["<b>InternalController</b><br/>[Component: REST]<br/>Clears all data"]:::component
  end

  db[("<b>detection</b><br/>[Database: PostGIS]")]:::db

  kin --> listener
  listener --> kout
  listener --> detector
  gw --> internal
  internal --> detector
  detector --> matcher
  detector --> repo
  repo --> db

  classDef container fill:#1f6fb8,stroke:#155084,color:#fff
  classDef component fill:#85bbf0,stroke:#5d9bd3,color:#111
  classDef infra fill:#7a4b00,stroke:#523200,color:#fff
  classDef db fill:#2f6b45,stroke:#1f482e,color:#fff
```

## 4. UML sequence: from a drive to a pothole on the map

```mermaid
sequenceDiagram
  autonumber
  actor Car as Car or simulator
  participant N as nginx
  participant G as Gateway (replica 1)
  participant K as Kafka
  participant D as Detection
  participant R as Road map
  participant P as Redis
  participant G2 as Gateway (replica 2)
  participant B as Browser

  B->>G2: open WebSocket /ws (through nginx)
  Car->>N: POST /api/v1/drives with JWT
  N->>G: next replica
  G->>G: check JWT and input
  G->>K: drives.raw
  K-->>G: stored
  G-->>Car: 202 Accepted
  K->>D: drive
  D->>D: count hits and passes in one transaction
  opt a pothole appeared, was felt again or was repaired
    D->>K: potholes.detected
    K->>R: pothole
    R->>R: store if the version is newer
    R->>P: publish hopa:live
    par every replica gets it
      P->>G: message
    and
      P->>G2: message
    end
    G2->>B: WebSocket message
    B->>B: redraw the map
  end
```

The car and the browser are connected to different replicas. Redis is what makes this work.

## 5. UML sequence: a PDF report, also when it fails

```mermaid
sequenceDiagram
  autonumber
  actor U as User
  participant G as Gateway
  participant Q as RabbitMQ
  participant W as Report service
  participant F as PDF function
  participant P as Redis

  U->>G: POST /api/v1/reports
  G->>Q: job to report.jobs
  Q-->>G: confirmed
  G-->>U: 202 Accepted, "Waiting"
  Q->>W: job
  loop up to 3 attempts, 2 s and 4 s apart
    W->>W: get potholes and streets
    W->>F: invoke
    F-->>W: PDF or error
  end
  alt PDF received
    W->>W: store PDF
    W-->>Q: acknowledge
    W->>P: report DONE
  else every attempt failed
    W-->>Q: reject
    Q->>Q: move job to report.failed
    Q->>W: failed job
    W->>P: report FAILED
  end
  P->>G: message
  G->>U: WebSocket message
  opt report is done
    U->>G: GET /api/v1/reports/{id}/pdf
    G-->>U: PDF
  end
```

If the report service is down, the job waits in RabbitMQ until it is back.

## 6. UML state machine: the life of a pothole

```mermaid
stateDiagram-v2
  [*] --> Candidate: one car feels something
  Candidate --> Active: 3 different cars, at least 20% of all
  Candidate --> [*]: 20 cars passed, not confirmed
  Active --> Active: felt or missed
  Active --> Repaired: too many misses in a row to be luck
  Repaired --> Active: 3 different cars, at least 20% of all
```

Candidates stay inside the detection service. Only active and repaired potholes are on the map.

## 7. UML class diagram: the detector

```mermaid
classDiagram
  direction LR
  class DriveListener {
    +onDrive(message)
  }
  class PotholeDetector {
    +handle(DriveEvent) List~PotholeEvent~
    +deleteAll()
    +cleanUp()
  }
  class SpotRepository {
    ~lock(names)
    ~findNear(DriveEvent) List~Spot~
    ~markHandled(driveId) boolean
    ~save(Spot)
    ~delete(id)
  }
  class DriveMatcher {
    ~match(DriveEvent, nearby)$ Result
  }
  class Result {
    <<record>>
    changed: List~Spot~
    deleted: List~UUID~
    news: List~Spot~
  }
  class Spot {
    <<record>>
    lat, lon, severity
    status: Status
    hits: int
    passes: int
    missesInARow: int
    version: long
    ~firstHit(bump, reporter, at)$ Spot
    ~hit(bump, reporter, at) Spot
    ~miss(at) Spot
    ~missesThatMeanRepaired() int
  }
  class Status {
    <<enumeration>>
    CANDIDATE
    ACTIVE
    REPAIRED
  }
  class DriveEvent {
    <<record>>
    id: UUID
    reporter: String
    points: List~Point~
    bumps: List~Bump~
    drivenAt: Instant
  }
  class PotholeEvent {
    <<record>>
    id: UUID
    status: ACTIVE or REPAIRED
    reports, passes: int
    version: long
  }

  DriveListener --> PotholeDetector
  DriveListener ..> DriveEvent : reads
  DriveListener ..> PotholeEvent : sends
  PotholeDetector --> SpotRepository
  PotholeDetector ..> DriveMatcher : uses
  DriveMatcher ..> Result : returns
  DriveMatcher ..> Spot : changes
  SpotRepository ..> Spot : stores
  Spot --> Status
```
