package tech.kayys.numou.deal.application.port.in;

import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.domain.*;
public interface DealQueries {
    Deal get(CommandContext context, DealId dealId);
}
