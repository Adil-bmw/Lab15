import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

public class SimpleProfiler {

    public static void profileTaskProcessor() {
        System.out.println("=== ПРОФИЛИРОВАНИЕ TASK PROCESSOR ===\n");

        TaskProcessor processor = new TaskProcessor();
        int threadCount = 10;
        int tasksPerThread = 100;

        // Тест 1: Добавление задач
        long addTasksTime = measureAddTasks(processor, threadCount, tasksPerThread);
        System.out.printf("Добавление %d задач: %d мс%n",
                threadCount * tasksPerThread, addTasksTime);

        // Тест 2: Обработка задач
        long processTasksTime = measureProcessTasks(processor, threadCount);
        System.out.printf("Обработка задач: %d мс%n", processTasksTime);

        // Тест 3: CPU vs Wall time
        measureCpuVsWallTime(processor);

        // Статистика
        System.out.println("\nСтатистика:");
        System.out.println("Обработано задач: " + processor.getProcessedCount());
    }

    private static long measureAddTasks(TaskProcessor processor,
                                        int threadCount,
                                        int tasksPerThread) {
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        long start = System.currentTimeMillis();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;
            futures.add(executor.submit(() -> {
                for (int j = 0; j < tasksPerThread; j++) {
                    String id = "task-" + threadIndex + "-" + j;
                    String data = "data-" + j;
                    int priority = j % 10;
                    processor.addTask(new Task(id, data, priority));
                }
            }));
        }

        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException e) {
                throw new RuntimeException(e);
            }
        }

        executor.shutdown();
        long end = System.currentTimeMillis();
        return end - start;
    }

    private static long measureProcessTasks(TaskProcessor processor,
                                            int threadCount) {
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        long start = System.currentTimeMillis();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(executor.submit(() -> {
                while (true) {
                    Task task = processor.getNextTask();
                    if (task == null) {
                        break;
                    }
                    processor.processTask(task);
                }
            }));
        }

        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException e) {
                throw new RuntimeException(e);
            }
        }

        executor.shutdown();
        long end = System.currentTimeMillis();
        return end - start;
    }

    private static void measureCpuVsWallTime(TaskProcessor processor) {
        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        if (!threadMXBean.isCurrentThreadCpuTimeSupported()) {
            System.out.println("CPU time не поддерживается на этой JVM");
            return;
        }
        if (!threadMXBean.isThreadCpuTimeEnabled()) {
            threadMXBean.setThreadCpuTimeEnabled(true);
        }

        long threadId = Thread.currentThread().getId();

        // Подготовим немного задач
        for (int i = 0; i < 200; i++) {
            processor.addTask(new Task("cpu-task-" + i, "data-" + i, i % 5));
        }

        long wallStart = System.nanoTime();
        long cpuStart = threadMXBean.getThreadCpuTime(threadId);

        // Выполним часть работы в текущем потоке
        while (true) {
            Task task = processor.getNextTask();
            if (task == null) break;
            processor.processTask(task);
        }

        long cpuEnd = threadMXBean.getThreadCpuTime(threadId);
        long wallEnd = System.nanoTime();

        long wallMs = (wallEnd - wallStart) / 1_000_000;
        long cpuMs = (cpuEnd - cpuStart) / 1_000_000;

        System.out.println("\nCPU vs Wall time:");
        System.out.printf("CPU time: %d мс%n", cpuMs);
        System.out.printf("Wall time: %d мс%n", wallMs);
    }

    public static void main(String[] args) {
        profileTaskProcessor();
    }
}
