# Hopa

A live pothole map of Cluj-Napoca. Cars report where they drove and what they felt. When enough cars feel
the same spot, a pothole appears on every open map. When they stop feeling it, Hopa knows it was repaired.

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
- **Place a pothole**: click **Place a pothole** in the Simulator tab, then a street, or call
  `POST /api/v1/admin/simulator/potholes`. Six cars drive over it. A blue ring that flashes is a car feeling
  something; after three different cars the pothole appears inside the dashed circle.
- **Repair**: click a pothole, then **Repair this road**. Cars drive over it, and after a while the map
  notices by itself. Place a pothole there again, and Hopa knows that it came back.
- **Random mode**: new potholes appear at random places on the streets.
- **PDF report**: log in, zoom to a part of the city and click **Create report** in the Reports tab.
- **By hand**: in Swagger, call `POST /api/v1/auth/login`, copy the token into **Authorize**, then send
  this to `POST /api/v1/bumps` three times, with reporter `car-1`, `car-2` and `car-3`:

```json
{ "lat": 46.7694, "lon": 23.5899, "severity": 4, "speedKmh": 40, "reporter": "car-1" }
```

## Architecture

All C4 and UML diagrams: [docs/architecture.md](docs/architecture.md)

```mermaid
flowchart LR
  B[Browser: shell] --> N[nginx + shell]
  N --> MM[Map micro frontend]
  N --> DM[Dashboard micro frontend]
  N --> PM[Phone micro frontend]
  SIM[Simulator] -- REST --> N
  N -- load balancing --> G1[Gateway 1]
  N --> G2[Gateway 2]
  G1 & G2 -- drives.raw --> K[[Kafka]]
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
| `frontend/projects/shell` | The page itself: layout, totals, loads the other two |
| `frontend/projects/map` | Micro frontend: the live map |
| `frontend/projects/dashboard` | Micro frontend: login, reports, simulator |
| `frontend/projects/phone` | Micro frontend: the page for guests with a phone |
| `frontend/projects/shared` | API client and live data, loaded once for all of them |
| `infra` | nginx and database setup |

## Course requirements

| Requirement | State |
| --- | --- |
| Secured REST API, more than 2 internal microservices | done: `SecurityConfig.java`, detection, road map, simulator |
| Load balancer and scalable WebSockets | done: `infra/nginx/default.conf`, `LiveSocket.java` (Redis) |
| Event streaming (Kafka) | done: `DriveController.java`, `DriveListener.java`, `PotholeListener.java` |
| Server-side notifications | done: `LiveSocket.java`, `live-data.ts` |
| Containers | done: `docker-compose.yml` |
| Message broker (RabbitMQ) | done: `gateway/ReportController.java`, `ReportWorker.java`, `ReportQueues.java` |
| FaaS | done: `functions/report-pdf/index.mjs`, called by `ReportMaker.java` |
| Micro frontends | done: `federation.config.mjs` in each app, `shell/src/app/remote.ts` (Native Federation) |
| UML and C4 diagrams | done: [docs/architecture.md](docs/architecture.md) |
| Tutorial | done: [docs/tutorial.md](docs/tutorial.md) |

See which gateway answers: the `X-Gateway-Instance` header changes between requests to
`http://localhost:8080/api/v1/potholes`.

## Use a real phone

A guest scans a QR code, rides along in a simulated car, and shakes the phone. The motion sensor measures
how strong it was, the car hits a pothole there, and other cars confirm it. The position is simulated, the
shake is real.

Phones share their motion sensor only over https, so Hopa needs a public address for the demo:

1. Set your own passwords. With the default ones, Hopa refuses every request from outside. In PowerShell:

   ```powershell
   function Secret { -join ((48..57) + (97..122) | Get-Random -Count 32 | ForEach-Object { [char]$_ }) }
   Set-Content .env "HOPA_JWT_SECRET=$(Secret)`nHOPA_ADMIN_PASSWORD=$(Secret)`nHOPA_DRIVER_PASSWORD=$(Secret)`nHOPA_SIMULATOR_PASSWORD=$(Secret)"
   notepad .env
   ```

2. Start Hopa with a tunnel and find the address, which ends in `trycloudflare.com`:

   ```
   docker compose --profile phone up -d --build
   docker compose logs tunnel
   ```

3. Open that address on the big screen, log in as `admin`, start Traffic, and click **Phones**, **Invite phones**.

Everyone who has the address can see the map while the tunnel runs. Stop it after the demo with
`docker compose stop tunnel`. The address is new after every start of the tunnel.

## How a pothole is recognised

A phone sends short pieces of road with the bumps felt on them. For every suspicious place, the detector
counts how many cars drove over it and how many of them felt something:

| Change | Rule |
| --- | --- |
| A place becomes a pothole | 3 different cars felt it, and they are at least 20% of all cars there |
| A false alarm is forgotten | 20 cars drove by and the first rule is still not true |
| A pothole counts as repaired | So many cars in a row felt nothing that it cannot be luck (8 cars if usually 80% feel it) |

The rules are in `Spot.java`. With simulated traffic (2000 cars, 10 minutes at 15x speed, a made-up street
grid with 60 hidden potholes and random false alarms), it found all 60 and showed no fake ones. Only
counting three cars, as the first version did, showed 85 fake ones on the same traffic.

Drivers are not identified: the gateway replaces the login name with a code that changes every day.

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
npm start                 # shell on http://localhost:4200
npm run start:map         # map alone on http://localhost:4201
npm run start:dashboard   # dashboard alone on http://localhost:4202
npm run start:phone       # phone page alone on http://localhost:4203
```

Start only the one you work on. Everything else comes from Docker on port 8080.

Each micro frontend has its own container and can be updated alone:
`docker compose up -d --build dashboard-mfe`. If one is down, the others keep working.
Backend tests: `mvn verify` in `backend` (Java 21).

Map: © OpenStreetMap contributors, tiles by OpenFreeMap.
