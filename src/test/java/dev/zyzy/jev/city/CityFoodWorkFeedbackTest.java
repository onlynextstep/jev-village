package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.Action;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class CityFoodWorkFeedbackTest {
    @Test void realNetworkFailureCodesRemainFactsInsteadOfThrowingDuringFallback() {
        var book=new CityFoodWorkFeedback();book.bind(UUID.randomUUID(),UUID.randomUUID(),0);
        book.record(90,Action.FARM,CityFoodWorkFeedback.Status.CANCELLED,"TIMEOUT");
        book.record(91,Action.STORE,CityFoodWorkFeedback.Status.CANCELLED,"HTTP_ERROR");
        assertEquals(List.of("TIMEOUT","HTTP_ERROR"),book.recent(100).stream()
                .map(CityFoodWorkFeedback.Entry::diagnostic).toList());
    }

    @Test void cancelledProposalRemainsCancellationAndQueuesFreshPlanningRatherThanWork() {
        var book=new CityFoodWorkFeedback();
        book.bind(UUID.randomUUID(),UUID.randomUUID(),7);
        book.record(90,Action.FARM,CityFoodWorkFeedback.Status.CANCELLED,"reply-low-confidence");
        assertEquals(List.of(new CityFoodWorkFeedback.Entry(90,Action.FARM,
                CityFoodWorkFeedback.Status.CANCELLED,"reply-low-confidence")),book.recent(100));
        assertEquals(290,CityChiefPlanClock.completed(90,1253,false));
    }

    @Test void lastEightActualResultsAreImmutableAndCannotCrossCityLeaderOrEpoch() {
        var city=UUID.randomUUID();var leader=UUID.randomUUID();var book=new CityFoodWorkFeedback();
        book.bind(city,leader,1);
        for(int i=0;i<10;i++)book.record(i,Action.STORE,CityFoodWorkFeedback.Status.DECLINED,"declined");
        var captured=book.recent(20);
        assertEquals(8,captured.size());assertEquals(2,captured.getFirst().tick());
        assertThrows(UnsupportedOperationException.class,()->captured.clear());
        book.bind(city,leader,1);assertEquals(captured,book.recent(20));
        book.bind(city,leader,2);assertTrue(book.recent(20).isEmpty());
        book.record(21,Action.BAKE,CityFoodWorkFeedback.Status.COMPLETED,"baked");
        assertEquals(8,captured.size());
        book.bind(city,UUID.randomUUID(),2);assertTrue(book.recent(22).isEmpty());
        book.record(23,Action.FARM,CityFoodWorkFeedback.Status.FAILED,"crop-changed");
        book.bind(UUID.randomUUID(),leader,2);assertTrue(book.recent(24).isEmpty());
    }

    @Test void feedbackDoesNotInventFutureEventsOrAdmitNonFoodEconomicWork() {
        var book=new CityFoodWorkFeedback();book.bind(UUID.randomUUID(),UUID.randomUUID(),0);
        book.record(50,Action.BAKE,CityFoodWorkFeedback.Status.COMPLETED,"baked");
        assertTrue(book.recent(49).isEmpty());assertEquals(1,book.recent(50).size());
        assertThrows(IllegalArgumentException.class,()->book.record(51,Action.WORK,
                CityFoodWorkFeedback.Status.COMPLETED,"worked"));
    }
}
