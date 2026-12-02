package studio.vhydra.grain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** One decode per icon. A recycled cell only receives the result of its current request. */
final class IconRequests<K,V> {
    private final Map<K,List<V>> waiting=new HashMap<>();
    private final Function<V,Object> binding;
    IconRequests(Function<V,Object> binding) { this.binding=binding; }

    boolean join(K key,V view) {
        List<V> views=waiting.get(key);
        if (views==null) {
            waiting.put(key,new ArrayList<>(List.of(view)));
            return true;
        }
        if (!views.contains(view)) views.add(view);
        return false;
    }
    List<V> finish(K key) {
        List<V> views=waiting.remove(key);
        if (views==null) return List.of();
        views.removeIf(v->!key.equals(binding.apply(v)));
        return views;
    }
    void clear() { waiting.clear(); }
}
