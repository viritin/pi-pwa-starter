package demo;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints use what Spring Security has: they need a sign-in unless the
 * application says otherwise, and the same roles apply.
 */
@RestController
public class MessagesController {

    private final Guestbook guestbook;

    public MessagesController(Guestbook guestbook) {
        this.guestbook = guestbook;
    }

    @GetMapping("/api/messages/count")
    public int count() {
        return guestbook.messages().size();
    }

    @GetMapping("/api/messages/authors")
    @PreAuthorize("hasRole('moderator')")
    public String authors() {
        return String.join(",", guestbook.messages().stream().map(Guestbook.Message::author).distinct().toList());
    }
}
