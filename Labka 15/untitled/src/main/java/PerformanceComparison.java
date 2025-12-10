import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class PerformanceComparison {

    private static final int THREAD_COUNT = 10;
    private static final int TASKS_PER_THREAD = 1000;

    public static void main(String[] args) throws Exception {
        System.out.println("╔══════════════════════════════════════════════╗");
        System.out.println("║ СРАВНЕНИЕ ПРОИЗВОДИТЕЛЬНОСТИ                ║");
        System.out.println("╚══════════════════════════════════════════════╝\n");

        // Тест проблемной версии
        System.out.println("--- Проблемная версия (synchronized) ---");
        long timeSynchronized = testProcessor(new TaskProcessor());

        System.out.println();

        // Тест оптимизированной версии
        System.out.println("--- Оптимизированная версия ---");
        long timeOptimized = testProcessor(new TaskProcessorOptimized());

        // Результаты
        System.out.println("\n═══════════════════════════════════════════════");
        System.out.println("РЕЗУЛЬТАТЫ:");
        System.out.printf("Проблемная версия: %d мс%n", timeSynchronized);
        System.out.printf("Оптимизированная: %d мс%n", timeOptimized);

        double speedup = (double) timeSynchronized / timeOptimized;
        System.out.printf("Ускорение: %.2fx%n", speedup);
        System.out.println("═══════════════════════════════════════════════");
    }

    private static long testProcessor(Object processor) throws Exception {
        Class<?> clazz = processor.getClass();
        Method addTask = clazz.getMethod("addTask", Task.class);
        Method getNextTask = clazz.getMethod("getNextTask");
        Method processTask = clazz.getMethod("processTask", Task.class);
        Method getProcessedCount = clazz.getMethod("getProcessedCount");

        long start = System.currentTimeMillis();

        // 1. Фаза добавления задач
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < THREAD_COUNT; i++) {
            final int threadIndex = i;
            futures.add(executor.submit(() -> {
                for (int j = 0; j < TASKS_PER_THREAD; j++) {
                    Task task = new Task(
                            "pc-task-" + threadIndex + "-" + j,
                            "data-" + j,
                            j % 10
                    );
                    try {
                        addTask.invoke(processor, task);
                    } catch (IllegalAccessException | InvocationTargetException e) {
                        throw new RuntimeException(e);
                    }
                }
            }));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        executor.shutdown();

        // 2. Фаза обработки задач
        executor = Executors.newFixedThreadPool(THREAD_COUNT);
        futures.clear();
        for (int i = 0; i < THREAD_COUNT; i++) {
            futures.add(executor.submit(() -> {
                while (true) {
                    try {
                        Task task = (Task) getNextTask.invoke(processor);
                        if (task == null) {
                            break;
                        }
                        processTask.invoke(processor, task);
                    } catch (IllegalAccessException | InvocationTargetException e) {
                        throw new RuntimeException(e);
                    }
                }
            }));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        executor.shutdown();

        long end = System.currentTimeMillis();
        long total = end - start;

        int processed = (int) getProcessedCount.invoke(processor);
        System.out.printf("Добавление задач: ~%d мс%n", total);
        System.out.println("Обработано: " + processed + " задач");
        System.out.println("Общее время: " + total + " мс");

        return total;
    }
}
