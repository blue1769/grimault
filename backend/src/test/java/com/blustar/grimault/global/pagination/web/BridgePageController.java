package com.blustar.grimault.global.pagination.web;

import com.blustar.grimault.global.pagination.Cursor;
import com.blustar.grimault.global.pagination.CursorSlice;
import java.util.List;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BridgePageController extends BridgePageEndpoint {
    public record BridgeCursor(long id) implements Cursor {}
}

// javac emits a public visibility bridge on BridgePageController for this method.
class BridgePageEndpoint {
    @CursorPaginated(defaultSize = 3, maxSize = 5)
    @RequestMapping("/bridge")
    public CursorSlice<PageContent> page(CursorRequest<BridgePageController.BridgeCursor> request) {
        var cursor = request.getCursor();
        long id = cursor == null ? 0 : cursor.id();
        return new CursorSlice<>(
            List.of(new PageContent(request.getSize(), cursor == null ? null : Long.toString(id))),
            new BridgePageController.BridgeCursor(id + 1)
        );
    }
}

