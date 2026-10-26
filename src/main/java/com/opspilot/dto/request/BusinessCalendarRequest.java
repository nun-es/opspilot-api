package com.opspilot.dto.request;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;
public record BusinessCalendarRequest(@NotBlank @Size(max=100) String name,@NotBlank String timeZone,
        boolean twentyFourSeven,@Valid @NotNull List<Period> periods,@Valid @NotNull List<ExceptionDay> exceptions){
    public record Period(@Min(1) @Max(7) int dayOfWeek,@NotNull LocalTime start,@NotNull LocalTime end){}
    public record ExceptionDay(@NotNull LocalDate date,@NotBlank @Size(max=150) String name,boolean closed,LocalTime start,LocalTime end){}
}
