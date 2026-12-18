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

final case class DomainEventA(myPropertyA: String, myPropertyB: Int)
    extends CborSerializable
final case class DomainEventB(myPropertyX: String, myPropertyY: Int)
    extends CborSerializable

val someProcessorEvents: List[Any] =
  List(classOf[DomainEventA], classOf[DomainEventB])

class SomeProcessorType(listOfEvents: List[Any])
    extends BaseProcessor(listOfEvents):

  override def process(): Option[Done] =
    for
      eventA <- getEventByType[DomainEventA]
      eventB <- getEventByType[DomainEventB]
      _ = println(
        s"<< all events received for ${eventA.myPropertyA}, should send new command here >>"
      )
    yield Done

@main
def main(): Unit = {
  val system: ActorSystem[SpawnProtocol.Command] =
    ActorSystem(SpawnProtocol(), "TaggedActorsTyped")

  val field_to_match_1 = UUID.randomUUID().toString
  val field_to_match_2 = UUID.randomUUID().toString

  implicit val timeout: Timeout = 3.seconds
  implicit val scheduler = system.scheduler

  val managerActorFuture = system.ask[ActorRef[Any]](replyTo =>
    SpawnProtocol.Spawn(
      ProcessorManagerActor("processorManager"),
      "processorManager",
      Props.empty,
      replyTo
    )
  )
  val managerActor = Await.result(managerActorFuture, timeout.duration)
  println("Manager actor spawned")

  // A fresh processor per identifier, so identifiers never share events.
  // Its actor is named "some-process-<identifier>" and stops once process() returned Some(Done).
  managerActor ! RegisterProcessorFactory(
    name = "some-process",
    listOfEvents = someProcessorEvents,
    create = () => new SomeProcessorType(someProcessorEvents)
  )

  // Events may arrive in any order and interleaved between identifiers.
  managerActor ! ProcessEvent(
    DomainEventB(field_to_match_1, 2),
    field_to_match_1
  )
  managerActor ! ProcessEvent(
    DomainEventA(field_to_match_2, 3),
    field_to_match_2
  )
  managerActor ! ProcessEvent(
    DomainEventA(field_to_match_1, 1),
    field_to_match_1
  )
  managerActor ! ProcessEvent(
    DomainEventB(field_to_match_2, 4),
    field_to_match_2
  )

  Thread.sleep(1000) // let the processing actors finish before shutting down
  system.terminate()
}
