package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import stayhub.model.Review;

/** Moderation (UC-33) and the reply of the hotel manager (UC-30). */
class ReviewTest {
    private Review review() { return new Review(1, 10, 1, 20, 4, "Clean rooms and a friendly front desk.", false, null); }

    @Test void aManagerCanReplyToAVisibleReview() {
        Review r = review();
        r.reply("  Thank you, we hope to see you again.  ");
        assertEquals("Thank you, we hope to see you again.", r.getManagerReply());
    }

    @Test void aReplyNeedsOneToOneThousandCharacters() {
        Review r = review();
        assertThrows(IllegalArgumentException.class, () -> r.reply(" "));
        assertThrows(IllegalArgumentException.class, () -> r.reply("x".repeat(1001)));
    }

    @Test void aHiddenReviewCannotBeRepliedToUntilItIsShownAgain() {
        Review r = review();
        r.hide();
        assertTrue(r.isHidden());
        assertThrows(IllegalStateException.class, () -> r.reply("Thank you."));
        r.show();
        r.reply("Thank you.");
        assertEquals("Thank you.", r.getManagerReply());
    }
}
