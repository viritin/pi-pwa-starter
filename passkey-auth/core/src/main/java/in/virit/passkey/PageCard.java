package in.virit.passkey;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.dom.Style;

/**
 * The card of the sign-in pages: what the {@link SignInHeader} makes, a title, a few
 * words and what to do, centred under each other. Buttons and fields take the full
 * width.
 */
abstract class PageCard extends Card {

    private final Content content = new Content();

    /** @param header at the top of the card, or null */
    PageCard(Component header, String title, String text) {
        // One width for all, so stacked ones line up; never wider than the screen
        setWidth("24rem");
        setMaxWidth("100%");
        if (header != null) {
            content.add(header);
        }
        content.add(new Title(title), new Text(text));
        add(content);
    }

    void addContent(Component... components) {
        content.add(components);
    }

    private static class Content extends VerticalLayout {
        Content() {
            setAlignItems(Alignment.CENTER);
            getStyle().setPadding("1.25rem .5rem").setTextAlign(Style.TextAlign.CENTER);
        }
    }

    private static class Title extends H1 {
        Title(String text) {
            super(text);
            getStyle().setFontSize("1.5rem").setMargin("0");
        }
    }

    private static class Text extends Paragraph {
        Text(String text) {
            super(text);
            // Lines of even length, as centred ones look best
            getStyle().setMargin("0 0 1rem").set("text-wrap", "balance");
        }
    }
}
