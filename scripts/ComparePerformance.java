import java.nio.file.*;
import java.util.*;
public class ComparePerformance {
    record Metrics(double rps,double median,double p95,int errors,int count) {}
    public static void main(String[] args) throws Exception {
        Path root=Path.of(args[0]);var baseline=load(root,"baseline");var improved=load(root,"improved");
        System.out.println("Same fixture and GET /api/availability workload: 1000 slots, 990 booked; concurrency 4; 500 warmups; 5 x 2000 measured requests per phase.");
        System.out.println("phase,measured_requests,errors,aggregate_rps,pooled_median_ms,pooled_p95_ms");
        print("baseline",baseline);print("improved",improved);
        System.out.printf(Locale.ROOT,"Observed throughput change: %+.2f%%%n",100*(improved.rps/baseline.rps-1));
        System.out.printf(Locale.ROOT,"Observed median latency change: %+.2f%%%n",100*(improved.median/baseline.median-1));
        System.out.printf(Locale.ROOT,"Observed p95 latency change: %+.2f%%%n",100*(improved.p95/baseline.p95-1));
        System.out.println("Interpretation: local read-heavy workload only. Baseline throughput rose across rounds, suggesting ongoing warmup/environment effects. Five rounds in one JVM are not five independent experiments. Repeat runs would strengthen causal confidence; do not generalize to write-heavy traffic.");
        System.out.println("Tradeoff: availability scan/sort moves from every read to each committed mutation; cached immutable list adds memory and requires correct publication after persistence succeeds.");
    }
    static Metrics load(Path root,String phase) throws Exception {
        double seconds=0;int requests=0,errors=0,rounds=0;
        var summary=Files.readAllLines(root.resolve(phase+"-summary.csv"));
        for(String row:summary.subList(1,summary.size())) {
            var fields=row.split(",");int count=Integer.parseInt(fields[2]);
            if(!fields[3].equals("4"))throw new IllegalStateException("Concurrency differs");
            requests+=count;errors+=Integer.parseInt(fields[4]);seconds+=count/Double.parseDouble(fields[5]);rounds++;
        }
        var raw=Files.readAllLines(root.resolve(phase+"-raw.csv"));double[] timings=new double[raw.size()-1];
        for(int i=1;i<raw.size();i++)timings[i-1]=Double.parseDouble(raw.get(i).split(",")[3]);
        if(errors!=0 || requests!=10000 || rounds!=5 || timings.length!=requests)throw new IllegalStateException("Invalid or incomplete benchmark");
        Arrays.sort(timings);return new Metrics(requests/seconds,(timings[requests/2-1]+timings[requests/2])/2,timings[(int)Math.ceil(requests*.95)-1],errors,requests);
    }
    static void print(String phase,Metrics m) {
        System.out.printf(Locale.ROOT,"%s,%d,%d,%.3f,%.6f,%.6f%n",phase,m.count,m.errors,m.rps,m.median,m.p95);
    }
}
