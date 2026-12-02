package cn.frame;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;

public record AssetForm(@NotBlank @Size(max=100) String title,@Size(max=4000) String description,
    Long project,Long parent,@Size(max=50) List<@NotNull @Positive Long> tags,
    @Size(max=100) String tool,@Size(max=100) String model,@Size(max=8000) String prompt,
    @Size(max=8000) String negativePrompt,@Size(max=100) String seed,LocalDate generatedOn,
    @Size(max=1000) String sourceUrl,@Size(max=4000) String parameters) {
    public AssetForm {
        title=title==null?null:title.strip();
        description=Objects.toString(description,"").strip();
        tags=tags==null?List.of():new ArrayList<>(new LinkedHashSet<>(tags));
    }
}
