# Hopa

A live pothole map of Cluj-Napoca. Cars report the bumps they feel; when three different cars hit the
same spot, a pothole appears on every open map.

Project for the Service Oriented Architecture master's course at UBB.

## Run

You need Docker Desktop.

```
docker compose up -d --build
```

The first build downloads all libraries and takes several minutes. Check that every service is
`healthy` with `docker compose ps`.

| What | Where |
| --- | --- |
| Live map | http://localhost:8080 |
| API documentation | http://localhost:8080/swagger-ui.html |
| RabbitMQ management | http://localhost:15672 (`hopa` / `hopa`) |
| Logins (local only) | `admin` / `admin` (simulator and reports), `driver` / `driver` (reports) |

Port 8080 already used? Copy `.env.example` to `.env` and change `HOPA_PORT`.

On the first start, the simulator downloads the streets of Cluj from OpenStreetMap. The Start button
works as soon as that is done.

Stop with `docker compose down`. Add `-v` to delete the data too.

## Try it

- **Traffic mode**: cars drive on real streets, by default 15 times faster than in life. The city has
  hidden potholes that only the simulator knows. The panel shows how many the system has found.
- **Place a pothole**: click **Place a pothole on the map**, then a street, or call
  `POST /api/v1/admin/simulator/potholes`. Six cars drive over it. A white flash is a car feeling
  something; after three different cars the pothole appears inside the dashed circle.
- **Random mode**: new potholes appear at random places on the streets.
- **PDF report**: log in, zoom to a part of the city and click **Create PDF report of this map view**.
- **By hand**: in Swagger, call `POST /api/v1/auth/login`, copy the token into **Authorize**, then send
  this to `POST /api/v1/bumps` three times, with reporter `car-1`, `car-2` and `car-3`:

```json
{ "lat": 46.7694, "lon": 23.5899, "severity": 4, "speedKmh": 40, "reporter": "car-1" }
```

## Architecture

```mermaid
flowchart LR
  B[Browser: Angular + MapLibre] --> N[nginx]
  SIM[Simulator] -- REST --> N
  N -- load balancing --> G1[Gateway 1]
  N --> G2[Gateway 2]
  G1 & G2 -- bumps.raw --> K[[Kafka]]
  K --> D[Detection]
  D --> DDB[(PostGIS: detection)]
  D -- potholes.detected --> K
  K --> R[Road map]
  R --> RDB[(PostGIS: roadmap)]
  G1 & G2 -- queries --> R
  R -- new pothole --> P[(Redis pub/sub)]
  SIM -- car positions --> P
  P --> G1 & G2
  G1 & G2 -- WebSocket --> N
  G1 & G2 -- report.jobs --> Q[[RabbitMQ]]
  Q --> REP[Report service]
  REP -- potholes --> R
  REP -- streets --> SIM
  REP -- invoke --> F[PDF function, FaaS]
  REP --> PDB[(PostgreSQL: report)]
  REP -- report ready --> P
```

| Folder | What it does |
| --- | --- |
| `backend/gateway` | Public REST API, JWT login, WebSocket. Runs twice |
| `backend/detection-service` | Turns bumps into potholes |
| `backend/roadmap-service` | Answers map queries, announces changes |
| `backend/simulator-service` | Cars on the streets of Cluj |
| `backend/report-service` | Takes report jobs from RabbitMQ and stores the PDFs |
| `functions/report-pdf` | AWS Lambda function that draws the PDF |
| `backend/contracts` | Event formats and topic names shared by the services |
| `frontend` | Live map and simulator controls |
| `infra` | nginx and database setup |

## Course requirements

| Requirement | State |
| --- | --- |
| Secured REST API, more than 2 internal microservices | done: `SecurityConfig.java`, detection, road map, simulator |
| Load balancer and scalable WebSockets | done: `infra/nginx/default.conf`, `LiveSocket.java` (Redis) |
| Event streaming (Kafka) | done: `BumpController.java`, `BumpListener.java`, `PotholeListener.java` |
| Server-side notifications | done: `LiveSocket.java`, `live-data.ts` |
| Containers | done: `docker-compose.yml` |
| Message broker (RabbitMQ) | done: `gateway/ReportController.java`, `ReportWorker.java`, `ReportQueues.java` |
| FaaS | done: `functions/report-pdf/index.mjs`, called by `ReportMaker.java` |
| Micro frontends | to do: split map and dashboard |
| UML and C4 diagrams | to do |
| Tutorial | to do |

See which gateway answers: the `X-Gateway-Instance` header changes between requests to
`http://localhost:8080/api/v1/potholes`.

## Kafka or RabbitMQ?

Bumps are a stream: many consumers may read them, in order, and read them again later. That is Kafka.
A report is a job: exactly one worker does it, tries again when it fails, and then it is gone. That is
RabbitMQ. A job gets 3 attempts and then moves to the queue `report.failed`.

To see it, stop the function and create a report. After about 6 seconds the map says that it failed:

```
docker compose stop report-function
docker compose start report-function
```

## Develop

Run the services in Docker and the web app on your PC (Node 24):

```
cd frontend
npm install
npm start
```

It opens on http://localhost:4200 and uses the API on port 8080.
Backend tests: `mvn verify` in `backend` (Java 21).

Map: © OpenStreetMap contributors, tiles by OpenFreeMap.
