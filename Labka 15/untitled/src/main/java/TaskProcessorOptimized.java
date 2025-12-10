import java.util.Comparator;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

public class TaskProcessorOptimized {

    // ОПТИМИЗАЦИЯ 1: Используйте concurrent коллекции
    private final PriorityBlockingQueue<Task> tasks;
    private final ConcurrentHashMap<String, String> cache;
    private final AtomicInteger processedCount;

    // ОПТИМИЗАЦИЯ 6: Кэшируем статистику
    private volatile Map<TaskStatus, Long> cachedStatistics;
    private volatile long lastStatsUpdate;
    private static final long STATS_CACHE_DURATION = 1000; // 1 секунда

    public TaskProcessorOptimized() {
        this.tasks = new PriorityBlockingQueue<>(
                100,
                Comparator.comparingInt(Task::getPriority).reversed()
        );
        this.cache = new ConcurrentHashMap<>();
        this.processedCount = new AtomicInteger(0);

        EnumMap<TaskStatus, Long> initial = new EnumMap<>(TaskStatus.class);
        for (TaskStatus status : TaskStatus.values()) {
            initial.put(status, 0L);
        }
        this.cachedStatistics = initial;
        this.lastStatsUpdate = 0L;
    }

    // ОПТИМИЗАЦИЯ 2: Убрана синхронизация для добавления
    public void addTask(Task task) {
        // Используем неблокирующую потокобезопасную очередь
        tasks.put(task);
    }

    // ОПТИМИЗАЦИЯ 3: Используем неблокирующую очередь
    public Task getNextTask() {
        return tasks.poll();
    }

    // ОПТИМИЗАЦИЯ 4: Вынесите тяжёлые вычисления из критической секции
    public String processTask(Task task) {
        if (task == null) {
            return null;
        }

        task.setStatus(TaskStatus.PROCESSING);
        long startTime = System.nanoTime();

        String cacheKey = task.getId();

        // computeIfAbsent выполняет тяжёлые вычисления без внешнего synchronized,
        // блокировка осуществляется только на уровне ConcurrentHashMap для конкретного ключа.
        String result = cache.computeIfAbsent(cacheKey, k -> performHeavyComputation(task.getData()));

        task.setStatus(TaskStatus.COMPLETED);
        task.setProcessingTime(System.nanoTime() - startTime);
        processedCount.incrementAndGet();

        return result;
    }

    private String performHeavyComputation(String data) {
        // Та же логика, но вне synchronized
        try {
            Thread.sleep(50);

            StringBuilder result = new StringBuilder();
            for (int i = 0; i < 1000; i++) {
                result.append(data.hashCode() + i);
            }

            return result.toString();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    // ОПТИМИЗАЦИЯ 5: Lock-free чтение счётчика
    public int getProcessedCount() {
        return processedCount.get();
    }

    public int getPendingCount() {
        return tasks.size();
    }

    public Map<TaskStatus, Long> getStatistics() {
        long now = System.currentTimeMillis();
        Map<TaskStatus, Long> localStats = cachedStatistics;

        if (localStats == null || (now - lastStatsUpdate) > STATS_CACHE_DURATION) {
            synchronized (this) {
                if (cachedStatistics == null || (now - lastStatsUpdate) > STATS_CACHE_DURATION) {
                    EnumMap<TaskStatus, Long> stats = new EnumMap<>(TaskStatus.class);
                    for (TaskStatus status : TaskStatus.values()) {
                        stats.put(status, 0L);
                    }

                    for (Task task : tasks) {
                        TaskStatus status = task.getStatus();
                        stats.put(status, stats.get(status) + 1);
                    }

                    cachedStatistics = stats;
                    lastStatsUpdate = now;
                    localStats = stats;
                } else {
                    localStats = cachedStatistics;
                }
            }
        }
        return localStats;
    }
}
