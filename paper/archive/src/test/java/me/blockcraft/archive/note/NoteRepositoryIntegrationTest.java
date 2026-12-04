package me.blockcraft.archive.note;

import me.blockcraft.api.world.Point;
import me.blockcraft.common.db.TestDatabase;
import me.blockcraft.common.player.PlayerReference;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class NoteRepositoryIntegrationTest {

    @Rule
    public final TestDatabase database = new TestDatabase();

    @Test
    public void aNoteKeepsItsAuthor() {
        database.db().migrate();
        var notes = new NoteRepository(database.db());
        var author = PlayerReference.known(UUID.randomUUID(), "Curator");

        notes.add("hall", new Point(1, 2, 3, 90, 0), author, "Hallo");

        assertEquals(List.of(author), notes.list("hall").stream().map(Note::author).toList());
    }
}
