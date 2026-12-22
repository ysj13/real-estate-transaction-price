package com.realestate.transaction.job;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 오래 걸리는 적재를 뒤에서 한 번에 하나만 돌린다. 적재기마다 하나씩 가진다.
 * 돌고 있는 동안 다시 시작하면 무시하고, 중지 요청은 하는 일이 {@link #stopRequested()} 를 보고 스스로 멈춘다.
 */
public final class SingleRun {

    private final ExecutorService executor;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean stopRequested;

    /** @param threadName 로그에 보이는 스레드 이름 */
    public SingleRun(String threadName) {
        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * @param task 할 일. 예외는 task 안에서 처리한다
     * @return 새로 시작했으면 true, 이미 돌고 있으면 false
     */
    public boolean start(Runnable task) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        stopRequested = false;
        executor.submit(() -> {
            try {
                task.run();
            } finally {
                running.set(false);
            }
        });
        return true;
    }

    public void requestStop() {
        stopRequested = true;
    }

    public boolean stopRequested() {
        return stopRequested;
    }

    public boolean isRunning() {
        return running.get();
    }

    /**
     * 호출 사이에 쉰다.
     *
     * @return 다 쉬었으면 true, 서버가 꺼지는 중이라 깨어났으면 false
     */
    public static boolean sleep(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** 서버가 꺼질 때 부른다. */
    public void shutdown() {
        stopRequested = true;
        executor.shutdownNow();
    }
}
