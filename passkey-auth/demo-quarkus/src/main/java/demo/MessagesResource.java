package demo;

import io.quarkus.security.Authenticated;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/** Endpoints use what Quarkus has: the same accounts and roles apply. */
@Path("/api/messages")
@Authenticated
public class MessagesResource {

    private final Guestbook guestbook;

    public MessagesResource(Guestbook guestbook) {
        this.guestbook = guestbook;
    }

    @GET
    @Path("count")
    public int count() {
        return guestbook.messages().size();
    }

    @GET
    @Path("authors")
    @RolesAllowed("moderator")
    public String authors() {
        return String.join(",", guestbook.messages().stream().map(Guestbook.Message::author).distinct().toList());
    }
}
