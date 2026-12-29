package demo;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The messages, newest first; in memory only, as this is a demo of signing in. */
@ApplicationScoped
public class Guestbook {

    public record Message(String author, String text) {
    }

    private final List<Message> messages = new CopyOnWriteArrayList<>();

    public List<Message> messages() {
        return List.copyOf(messages);
    }

    public void add(Message message) {
        messages.addFirst(message);
    }

    public void clear() {
        messages.clear();
    }
}
