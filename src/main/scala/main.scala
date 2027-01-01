// TASK 6: Import block comments
// Pekko imports: ActorRef (reference to actors), ActorSystem (JVM runtime container), Props (actor creation config),
// SpawnProtocol (enables programmatic actor spawning), AskPattern (send message and wait for reply via Future),
// Timeout (max wait time), Done (completion signal)
// ES-Processor import: BaseProcessor (core library trait handling event aggregation per identifier)
// Local actors: CborSerializable (marker trait for message serialization), ProcessEvent (message type),
// ProcessorManagerActor (central router), RegisterProcessorFactory (register processor with manager)
import org.apache.pekko.actor.typed.{
  ActorRef,
  ActorSystem,
  Props,
  SpawnProtocol
}
import org.apache.pekko.actor.typed.scaladsl.AskPattern.*
import org.apache.pekko.util.Timeout
import processors.BaseProcessor
import actors.{
  CborSerializable,
  ProcessEvent,
  ProcessorManagerActor,
  RegisterProcessorFactory
}
import org.apache.pekko.Done

import java.util.UUID
import scala.concurrent.Await
import scala.concurrent.duration.DurationInt

// TASK 7: Event definitions - these are the event types this processor listens for
// DomainEventA: First event type. Extends CborSerializable (Pekko requirement for actor message serialization).
final case class DomainEventA(myPropertyA: String, myPropertyB: Int)
    extends CborSerializable
// DomainEventB: Second event type. Both A and B must arrive per identifier before processor triggers.
// CborSerializable trait enables CBOR encoding for message passing between actors in Pekko typed actor system.
final case class DomainEventB(myPropertyX: String, myPropertyY: Int)
    extends CborSerializable

val someProcessorEvents: List[Any] =
  List(classOf[DomainEventA], classOf[DomainEventB])

// TASK 8: SomeProcessorType class - extends BaseProcessor from es-processors library.
// BaseProcessor handles event aggregation per identifier automatically; developer only implements matching logic.
// Reference: https://github.com/weemen/es-processors
class SomeProcessorType(listOfEvents: List[Any])
    extends BaseProcessor(listOfEvents):

  // Declares which event types this processor matches (DomainEventA, DomainEventB).
  // BaseProcessor collects events of these types per identifier.
  // Triggered when all required events have been received.
  // Uses getEventByType[T]() to extract events by type from aggregated collection.
  override def process(): Option[Done] =
    for
      eventA <- getEventByType[DomainEventA]
      eventB <- getEventByType[DomainEventB]
      // Event sequence matching: if both events present, yields Done (signals processor completion).
      // Processor stops after process() returns Some(Done). None means: keep waiting.
      _ = println(
        s"<< all events received for ${eventA.myPropertyA}, should send new command here >>"
      )
    // Some(Done) tells BaseProcessor: all required work complete, stop this processor instance.
    yield Done

// TASK 9: Scala 3 entry point. See: https://docs.scala-lang.org/scala3/book/taste-hello-world.html
@main
def main(): Unit = {
  // TASK 9: ActorSystem is the JVM runtime container for all actors.
  // Created with SpawnProtocol() for programmatic actor spawning at runtime.
  // SpawnProtocol enables dynamic actor creation. Required so ProcessorManagerActor can be spawned from main,
  // then other processors from manager.
  val system: ActorSystem[SpawnProtocol.Command] =
    ActorSystem(SpawnProtocol(), "TaggedActorsTyped")

  // Create two unique identifiers to demonstrate multiple processor instances with interleaved events
  val field_to_match_1 = UUID.randomUUID().toString
  val field_to_match_2 = UUID.randomUUID().toString

  // Timeout(3.seconds) limits how long we wait for manager spawning. If timeout exceeded, exception thrown.
  implicit val timeout: Timeout = 3.seconds
  implicit val scheduler = system.scheduler

  // TASK 10: Use system.ask[ActorRef[Any]] to spawn manager and wait for its ActorRef.
  // Ask pattern converts message to Future; Ask blocks until reply received.
  // Why spawn manager first: ProcessorManagerActor must exist before events sent.
  // Manager routes events to processor instances. Factory registration must succeed first.
  val managerActorFuture = system.ask[ActorRef[Any]](replyTo =>
    // Tells ActorSystem: create new actor named 'processor-manager' with behavior ProcessorManagerActor.apply().
    // Props.empty = no custom properties needed.
    SpawnProtocol.Spawn(
      ProcessorManagerActor("processorManager"),
      "processorManager",
      Props.empty,
      replyTo
    )
  )
  // system.ask returns Future[ActorRef[Any]], then Await.result() blocks until manager created or timeout
  // (3.seconds) occurs. Alternative: could use onComplete callback.
  val managerActor = Await.result(managerActorFuture, timeout.duration)
  // Manager now ready. It waits for RegisterProcessorFactory message, then routes ProcessEvent messages
  // to appropriate processor instances.
  println("Manager actor spawned")

  // TASK 11: Register factory with ProcessorManagerActor. Manager will create SomeProcessorType instances
  // on-demand per identifier.
  // Factory name becomes actor name prefix. Each processor instance named 'some-process-<identifier>'.
  // Different identifiers → different processor actors.
  // List[Class[_]] of event types this processor matches. Manager uses this to route events to correct processors.
  // Lambda creates fresh SomeProcessorType instance per identifier. Called by manager for EACH new identifier;
  // instances NEVER share state.
  // CRITICAL: IDENTIFIER ISOLATION GUARANTEE: Each unique identifier (e.g., 'user-123', 'user-456') gets
  // its own processor actor. Events for 'user-123' ONLY go to its processor, NEVER shared with 'user-456'.
  // This is the key to event-sourcing architecture—no contention, correct isolation.
  managerActor ! RegisterProcessorFactory(
    name = "some-process",
    listOfEvents = someProcessorEvents,
    create = () => new SomeProcessorType(someProcessorEvents)
  )

  // TASK 12: Send events to ProcessorManagerActor. Manager routes by identifier:
  // ProcessEvent(..., 'field_to_match_1') goes to 'some-process-field_to_match_1' actor.
  // DomainEventB for field_to_match_1. Event arrives first, but processor waits for both A and B.
  managerActor ! ProcessEvent(
    DomainEventB(field_to_match_1, 2),
    field_to_match_1
  )
  // DomainEventA for field_to_match_2. Different identifier, different processor actor. No interference.
  managerActor ! ProcessEvent(
    DomainEventA(field_to_match_2, 3),
    field_to_match_2
  )
  // DomainEventA for field_to_match_1. Now processor has both A and B for field_to_match_1;
  // process() should trigger.
  managerActor ! ProcessEvent(
    DomainEventA(field_to_match_1, 1),
    field_to_match_1
  )
  // DomainEventB for field_to_match_2. Now processor has both A and B for field_to_match_2;
  // process() should trigger.
  managerActor ! ProcessEvent(
    DomainEventB(field_to_match_2, 4),
    field_to_match_2
  )
  // Events can arrive in any order (at-most-once delivery via tell !). Processor only fires when ALL
  // required events collected. Different identifiers interleave independently.

  // TASK 13: DEMO ONLY: wait 1 second for events to process and processors to complete.
  // Production uses Coordinated Shutdown protocol.
  // See: https://pekko.apache.org/docs/pekko/1.1.x/typed/fault-tolerance.html
  Thread.sleep(1000)
  // Gracefully shut down ActorSystem. Stops all actors, releases resources, exits JVM.
  // Blocks awaiting shutdown completion (typical timeout 3 seconds).
  system.terminate()
  // Processor lifecycle: When process() returns Some(Done), BaseProcessor stops that processor instance
  // automatically. Manager continues until ActorSystem terminates.
}
