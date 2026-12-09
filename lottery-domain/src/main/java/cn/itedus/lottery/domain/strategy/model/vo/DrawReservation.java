package cn.itedus.lottery.domain.strategy.model.vo;

public final class DrawReservation {

    public enum State {
        PREPARING, PENDING, CONFIRMED
    }

    private final long id;
    private final long takeId;
    private final String userId;
    private final long strategyId;
    private final String awardId;
    private final State state;

    public DrawReservation(long id, long takeId, String userId, long strategyId, String awardId, State state) {
        this.id = id;
        this.takeId = takeId;
        this.userId = userId;
        this.strategyId = strategyId;
        this.awardId = awardId;
        this.state = state;
    }

    public long getId() {
        return id;
    }

    public long getTakeId() {
        return takeId;
    }

    public String getUserId() {
        return userId;
    }

    public long getStrategyId() {
        return strategyId;
    }

    public String getAwardId() {
        return awardId;
    }

    public State getState() {
        return state;
    }
}
