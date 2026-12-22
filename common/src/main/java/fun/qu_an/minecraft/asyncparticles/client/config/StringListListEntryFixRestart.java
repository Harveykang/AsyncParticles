package fun.qu_an.minecraft.asyncparticles.client.config;

import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.cloth_config.AccessorAbstractConfigEntry;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.cloth_config.AccessorAbstractConfigListEntry;
import fun.qu_an.minecraft.asyncparticles.client.mixin.compat.cloth_config.AccessorBaseListEntry;
import me.shedaniel.clothconfig2.gui.entries.StringListListEntry;

public class StringListListEntryFixRestart extends StringListListEntry {
	private final boolean requiresRestart;

	public StringListListEntryFixRestart(StringListListEntry toFix) {
		super(toFix.getFieldName(),
			toFix.getValue(),
			toFix.isExpanded(),
			toFix.getTooltipSupplier(),
			((AccessorAbstractConfigEntry) toFix).asyncparticles$getSaveCallback(),
			((AccessorBaseListEntry) toFix).asyncparticles$getDefaultValue(),
			((AccessorBaseListEntry) toFix).asyncparticles$getResetWidget().getMessage(),
			false,
			toFix.isDeleteButtonEnabled(),
			toFix.insertInFront());
		this.requiresRestart = ((AccessorAbstractConfigListEntry) toFix).asyncparticles$isRequiresRestart();
		this.cellErrorSupplier = toFix.getCellErrorSupplier();
	}

	@Override
	public boolean isRequiresRestart() {
		return requiresRestart ||
			   super.isRequiresRestart();
	}
}
