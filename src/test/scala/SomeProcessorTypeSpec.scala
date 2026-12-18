import org.apache.pekko.actor.testkit.typed.scaladsl.ScalaTestWithActorTestKit
import org.scalatest.wordspec.AnyWordSpecLike
import actors.{ProcessEvent, ProcessorManagerActor, RegisterProcessorFactory}
import org.apache.pekko.Done

import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import scala.jdk.CollectionConverters.*

/** SomeProcessorType that records which identifiers it finished. */
class RecordingProcessor(finished: ConcurrentLinkedQueue[String])
    extends SomeProcessorType(someProcessorEvents):
  override def process(): Option[Done] =
    super.process().map { done =>
      getEventByType[DomainEventA].foreach(a => finished.add(a.myPropertyA))
      done
    }

class SomeProcessorTypeSpec
    extends ScalaTestWithActorTestKit
    with AnyWordSpecLike {

  "SomeProcessorType" should {
    "process events per identifier once all required events are received" in {
      val id1 = UUID.randomUUID().toString
      val id2 = UUID.randomUUID().toString
      val finished = new ConcurrentLinkedQueue[String]()

      val managerActor = spawn(
        ProcessorManagerActor("testProcessorManager"),
        "testProcessorManager"
      )

      managerActor ! RegisterProcessorFactory(
        name = "some-process",
        listOfEvents = someProcessorEvents,
        create = () => new RecordingProcessor(finished)
      )
      managerActor ! ProcessEvent(DomainEventB(id1, 2), id1)
      managerActor ! ProcessEvent(DomainEventA(id2, 3), id2)
      managerActor ! ProcessEvent(DomainEventA(id1, 1), id1)

      eventually {
        assert(finished.asScala.toList == List(id1))
      }

      managerActor ! ProcessEvent(DomainEventB(id2, 4), id2)

      eventually {
        assert(finished.asScala.toSet == Set(id1, id2))
      }
    }
  }
}
