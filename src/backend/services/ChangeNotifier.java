package backend.services;
import backend.hospital.Entity;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ChangeNotifier {
        // Observer pattern: the screens subscribe here and refresh when something is saved.
        public interface Listener {
            void onChange(Entity changed);
        }

        private final List<Listener> listeners = new CopyOnWriteArrayList<>();

        public void subscribe(Listener listener) { listeners.add(listener); }

        public void unsubscribe(Listener listener) { listeners.remove(listener); }

        public void announce(Entity changed) {
            for (Listener listener : listeners) {
                listener.onChange(changed);
            }
        }
    }

