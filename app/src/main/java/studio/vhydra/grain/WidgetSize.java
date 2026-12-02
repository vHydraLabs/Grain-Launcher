package studio.vhydra.grain;

/** Host sizing in dp, including the space Android reserves around the provider's content. */
record WidgetSize(int min,int preferred,int max,boolean resizable) {
    static final int ROW_DP=80;
    static WidgetSize of(int targetRows,int initialDp,int minResizeDp,int maxResizeDp,int padding,boolean resize) {
        int initial=Math.max(ROW_DP,Math.max(initialDp+padding,Math.min(12,targetRows)*ROW_DP));
        int low=resize?Math.max(1,minResizeDp>0?minResizeDp+padding:ROW_DP):initial;
        int high=resize?(maxResizeDp>0?Math.max(low,maxResizeDp+padding):Math.max(low,Math.max(initial,12*ROW_DP))):initial;
        return new WidgetSize(low,Math.max(low,Math.min(high,initial)),high,resize && high>low);
    }
    int height(int rows) {
        return rows<=0?preferred:Math.max(min,Math.min(max,rows*ROW_DP));
    }
}
