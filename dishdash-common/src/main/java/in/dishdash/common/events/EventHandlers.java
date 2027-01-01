package in.dishdash.common.events;

import lombok.RequiredArgsConstructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;

/** Finds every {@link OnDomainEvent} method at startup. */
@RequiredArgsConstructor
public class EventHandlers implements SmartInitializingSingleton {
    /** {@code id} is {@code Class.method}: it is stored, so renaming a handler makes it run again for old events. */
    public record Handler(String id, Object bean, Method method) {
        void run(StoredEvent e) throws Exception {
            try {
                method.invoke(bean, e);
            } catch (InvocationTargetException x) {
                if (x.getCause() instanceof Exception c) throw c;
                throw x;
            }
        }
    }

    private final ApplicationContext context;
    private final Map<String, List<Handler>> byType = new HashMap<>();


    @Override
    public void afterSingletonsInstantiated() {
        for (String name : context.getBeanDefinitionNames()) {
            Class<?> declared = context.getType(name, false);
            if (declared == null || !declared.getName().startsWith("in.dishdash.")) continue;
            Object bean = context.getBean(name);
            Class<?> type = AopUtils.getTargetClass(bean);
            Map<Method, OnDomainEvent> found = MethodIntrospector.selectMethods(
                    type,
                    (MethodIntrospector.MetadataLookup<OnDomainEvent>)
                            m -> AnnotatedElementUtils.findMergedAnnotation(m, OnDomainEvent.class));
            found.forEach((m, a) -> {
                Method callable = AopUtils.selectInvocableMethod(m, bean.getClass());
                callable.setAccessible(true);
                Handler h = new Handler(type.getSimpleName() + "." + m.getName(), bean, callable);
                for (String t : a.value()) byType.computeIfAbsent(t, k -> new ArrayList<>()).add(h);
            });
        }
    }

    public List<Handler> forType(String type) {
        return byType.getOrDefault(type, List.of());
    }
}
