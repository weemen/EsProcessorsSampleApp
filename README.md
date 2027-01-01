# Sample App for using ES-Processor library.
This app demonstrates how to use the [ES-Processor](https://github.com/weemen/es-processors) library.

In main.scala you can see all the code that is needed to create a processor to use in your eventsourcing project.

## What Events Are Processed

This sample app demonstrates event aggregation by processing two event types:

- **DomainEventA**: Contains properties `myPropertyA` (String) and `myPropertyB` (Int)
- **DomainEventB**: Contains properties `myPropertyX` (String) and `myPropertyY` (Int)

The `SomeProcessorType` processor waits for **both** DomainEventA and DomainEventB to arrive (per identifier) before triggering the `process()` method. This is the core event aggregation pattern: collecting multiple event types per identifier before processing. See the `@main` function in `src/main/scala/main.scala` for implementation details.

## Architecture / Component Flow

The sample demonstrates a reactive event-processing architecture with the following components:

```
ActorSystem [main]
├── ProcessorManagerActor
│   ├── Processor Instance (identifier: user-123)
│   │   ├── BaseProcessor [aggregates events per identifier]
│   │   └── SomeProcessorType [process() logic]
│   └── Processor Instance (identifier: user-456)
│       ├── BaseProcessor
│       └── SomeProcessorType
└── Main [sends ProcessEvent messages]
```

**Flow**:
1. ActorSystem creates ProcessorManagerActor (central router)
2. ProcessorManagerActor receives RegisterProcessorFactory message with a factory lambda
3. When ProcessEvent arrives, ProcessorManagerActor creates a processor per unique identifier (on-demand)
4. BaseProcessor accumulates events by type; SomeProcessorType.process() executes when all required events arrive
5. When process() returns Some(Done), the processor instance stops; manager continues routing other events

See the `@main` function in `src/main/scala/main.scala` for the ActorSystem setup and processor flow.

## Event Aggregation Pattern (Saga)

This sample implements the **Event Aggregation** pattern, a variant of the **Saga pattern** used in event-sourcing architectures.

**Key Concepts**:

- **Event Aggregation**: Collects multiple event types (DomainEventA, DomainEventB) per identifier before triggering processing logic
- **Saga Pattern**: Each processor instance is a "saga participant" coordinating work across events
- **Identifier-Based Partitioning**: Each unique identifier (e.g., "user-123", "user-456") routes to an isolated processor actor—**different identifiers NEVER share state or events**. This is critical for correctness and concurrency safety.

**Why This Matters**:
- No contention between different identifiers (scalable)
- Guaranteed isolation (no cross-identifier bugs)
- Natural expression of business logic ("process order after payment AND confirmation received")

**References**:
- [Martin Fowler: Event Sourcing](https://martinfowler.com/eaaDev/EventSourcing.html#section-idea)
- [Microservices.io: Saga Pattern](https://microservices.io/patterns/data/saga.html#context)
- [ES-Processor Library](https://github.com/weemen/es-processors/tree/v0.0.3)

## Deployment & Runtime

**JVM Requirements**:
- Java 11 or later (Java 21 recommended for best performance)

**SBT Commands**:

- `sbt run` - Compile and run the sample app
- `sbt test` - Run unit tests (SomeProcessorTypeSpec validates processor behavior)
- `sbt compile` - Type-check and compile without running
- `sbt scalafmtAll` - Format all Scala code

**First-Run Guidance**:

The first `sbt run` or `sbt test` may take 30–60 seconds while SBT downloads dependencies. Subsequent runs are faster. The sample app will then print processed events and terminate gracefully (see the shutdown section in `src/main/scala/main.scala`).

**Continuous Integration**:

All changes are validated automatically by GitHub Actions:
- Format check: `sbt scalafmtCheckAll scalafmtSbtCheck`
- Unit tests: `sbt test`
- Triggers on every push to master and pull request

## Scaling Considerations

**Current Sample** (In-Process):

This sample runs all actors in a single JVM with in-process routing. All events are at-most-once delivery (no durability).

**Production Scenarios**:

- **Event Durability**: Add an event store (database, event log) to persist events for recovery and audit trails
- **Distributed Processing**: Use [Apache Pekko Sharding](https://pekko.apache.org/docs/pekko/1.1.x/typed/cluster-sharding.html) to scale across multiple JVMs or nodes
- **Graceful Shutdown**: Replace `Thread.sleep()` (demo only) with [Coordinated Shutdown](https://pekko.apache.org/docs/pekko/1.1.x/typed/fault-tolerance.html#coordinated-shutdown) for reliable shutdown in production
- **Event Ordering**: Consider implementing ordered event delivery if processing order matters for your domain

**Key Design Decision**:

This sample is a learning example, not a production blueprint. It demonstrates the core event-aggregation pattern without infrastructure complexity (persistence, distribution, clustering). Use it to understand architecture; apply patterns to your domain-specific needs.

## Run it
To run this sample app, follow these steps:
1. Clone the repository.
2. Install dependencies using sbt.
3. Run the application with `sbt run`.