import java.nio.file.*;
public class PerformanceFixture {
    public static void main(String[] args) throws Exception {
        Path output=Path.of(args[0]);
        StringBuilder json=new StringBuilder("{\"reservations\":[");
        for(int i=1;i<=990;i++) {
            if(i>1)json.append(',');
            json.append("{\"id\":\"fixture-").append(i).append("\",\"appointmentSlotId\":\"SLOT-")
                .append(String.format(java.util.Locale.ROOT,"%03d",i)).append("\",\"customerName\":\"Fixture Customer\",\"createdAt\":\"2026-12-06T12:00:00\"}");
        }
        json.append("],\"waitlist\":[]}");
        Files.writeString(output,json.toString());
        System.out.println("Fixture: 1000 configured slots, 990 reservations, 10 available; separate benchmark storage.");
    }
}
