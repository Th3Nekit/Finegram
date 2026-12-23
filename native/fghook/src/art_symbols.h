// It is licensed under GNU GPL v. 2 or later.
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

#pragma once

#include <string_view>

namespace fghook {

void *FindArtSymbolByPrefix(std::string_view prefix);

void ReleaseArtSymbols();

}
