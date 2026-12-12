package dev.zyzy.jev.debug;

import dev.zyzy.jev.mixin.VillagerEntityMixin;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PublicFoodPreviewTest {
    @Test void preservesTheFirstIndividualGuardEvenWhenTheOuterCheckAlsoFails() {
        var preview = LaborCandidateTrace.preview();
        assertNull(preview.firstBlocker());
        assertFalse(LaborCandidateTrace.blocked(preview, "choice.foodPlanOffer", false));
        assertTrue(LaborCandidateTrace.blocked(preview, "choice.foodRequestOffer", true));
        assertFalse(LaborCandidateTrace.check(preview, "context.personalFoodChoiceIdle", false));
        assertEquals("choice.foodRequestOffer", preview.firstBlocker());
        assertNull(LaborCandidateTrace.preview().firstBlocker());
    }

    @Test void missingControllerBlocksGrantWithoutInventingAPendingPrivateChoice() {
        VillagerDebugAccess resident = new VillagerEntityMixin() { };
        var city = UUID.randomUUID();
        var leader = UUID.randomUUID();
        assertFalse(resident.jev$canGrantApproach(city, leader, BlockPos.ORIGIN));
        assertEquals("controller-unavailable", resident.jev$grantApproachBlocker(city, leader, BlockPos.ORIGIN));
        assertFalse(resident.jev$personalFoodChoiceBusy());
        assertNull(resident.jev$personalFoodChoiceBlocker());
    }
}
