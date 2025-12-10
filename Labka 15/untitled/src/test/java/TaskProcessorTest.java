import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

public class TaskProcessorTest {

    private TaskProcessor processor;

    @BeforeEach
    public void setup() {
        processor = new TaskProcessor();
    }

    @Test
    @DisplayName("Тест базовой функциональности")
    public void testBasicFunctionality() {
        Task task = new Task("task-1", "data", 5);
        processor.addTask(task);

        Task retrieved = processor.getNextTask();
        assertNotNull(retrieved);
        assertEquals("task-1", retrieved.getId());
    }

    @Test
    @DisplayName("Тест параллельного добавления задач")
    public void testConcurrentAddTasks() throws InterruptedException {
        int threadCount = 10;
        int tasksPerThread = 100;

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;
            new Thread(() -> {
                try {
                    startLatch.await();
                    for (int j = 0; j < tasksPerThread; j++) {
                        String id = "concurrent-" + threadIndex + "-" + j;
                        processor.addTask(new Task(id, "data-" + j, j % 10));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            }).start();
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(10, TimeUnit.SECONDS));

        int expected = threadCount * tasksPerThread;
        assertEquals(expected, processor.getPendingCount());
    }

    @Test
    @DisplayName("Тест приоритетов задач")
    public void testTaskPriority() {
        processor.addTask(new Task("low", "data", 1));
        processor.addTask(new Task("medium", "data", 5));
        processor.addTask(new Task("high", "data", 10));

        Task first = processor.getNextTask();
        Task second = processor.getNextTask();
        Task third = processor.getNextTask();

        assertNotNull(first);
        assertNotNull(second);
        assertNotNull(third);

        assertEquals("high", first.getId());
        assertEquals("medium", second.getId());
        assertEquals("low", third.getId());
    }

    @Test
    @DisplayName("Тест обработки задач")
    public void testTaskProcessing() {
        Task task = new Task("task-1", "payload", 3);
        processor.addTask(task);

        Task toProcess = processor.getNextTask();
        assertNotNull(toProcess);

        String result = processor.processTask(toProcess);
        assertNotNull(result);
        assertEquals(TaskStatus.COMPLETED, toProcess.getStatus());
        assertTrue(toProcess.getProcessingTime() > 0);
        assertEquals(1, processor.getProcessedCount());
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    @DisplayName("Тест отсутствия deadlock")
    public void testNoDeadlock() throws InterruptedException {
        int threadCount = 5;
        int tasksPerThread = 50;

        // Сначала параллельно добавляем задачи
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;
            executor.submit(() -> {
                for (int j = 0; j < tasksPerThread; j++) {
                    processor.addTask(new Task("dl-" + threadIndex + "-" + j, "data", j % 10));
                }
            });
        }
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);

        // Потом параллельно обрабатываем
        ExecutorService workers = Executors.newFixedThreadPool(threadCount);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(workers.submit(() -> {
                while (true) {
                    Task t = processor.getNextTask();
                    if (t == null) break;
                    processor.processTask(t);
                }
            }));
        }
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (ExecutionException e) {
                fail(e);
            }
        }
        workers.shutdown();
        workers.awaitTermination(5, TimeUnit.SECONDS);

        // Если дошли до этого места без таймаута и исключений — deadlock нет
        assertTrue(processor.getProcessedCount() > 0);
    }

    @RepeatedTest(10)
    @DisplayName("Стресс-тест thread safety")
    public void stressTestThreadSafety() throws InterruptedException {
        int threadCount = 8;
        int tasksPerThread = 50;
        int expectedTasks = threadCount * tasksPerThread;

        // Фаза добавления
        ExecutorService addPool = Executors.newFixedThreadPool(threadCount);
        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;
            addPool.submit(() -> {
                for (int j = 0; j < tasksPerThread; j++) {
                    processor.addTask(new Task("stress-" + threadIndex + "-" + j, "data", j % 10));
                }
            });
        }
        addPool.shutdown();
        addPool.awaitTermination(10, TimeUnit.SECONDS);

        // Фаза обработки
        ExecutorService processPool = Executors.newFixedThreadPool(threadCount);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(processPool.submit(() -> {
                while (true) {
                    Task task = processor.getNextTask();
                    if (task == null) break;
                    String result = processor.processTask(task);
                    assertNotNull(result);
                }
            }));
        }

        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (ExecutionException e) {
                fail(e);
            }
        }
        processPool.shutdown();
        processPool.awaitTermination(10, TimeUnit.SECONDS);

        assertEquals(expectedTasks, processor.getProcessedCount());
    }

    @Test
    @DisplayName("Тест кэширования")
    public void testCaching() {
        Task task = new Task("cache-1", "payload", 1);

        long start1 = System.nanoTime();
        String first = processor.processTask(task);
        long time1 = System.nanoTime() - start1;

        long start2 = System.nanoTime();
        String second = processor.processTask(task);
        long time2 = System.nanoTime() - start2;

        assertEquals(first, second);
        // Ожидаем, что повторный вызов заметно быстрее за счёт кэша
        assertTrue(time2 < time1);
    }
}
